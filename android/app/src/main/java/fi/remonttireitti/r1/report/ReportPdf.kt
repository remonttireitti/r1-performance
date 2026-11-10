package fi.remonttireitti.r1.report

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Palvelurapportin PDF-tulostus.
 *
 * Raportti sisältää mittauksen tiedot, tuloksen (hyväksytyt / hylätty),
 * mittausarvot taulukkona ja paineen kulku käyränä. PDF jaetaan edelleen
 * esimerkiksi sähköpostilla tai asiakkaan raporttijärjestelmään.
 */
object ReportPdf {

    /** A4-arkin koko pisteinä. */
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842

    private const val MARGIN = 42f

    /**
     * Kirjoittaa raportin PDF-tiedostoksi.
     *
     * @param context sovelluksen konteksti
     * @param report tallennettu raportti
     * @param deviceLabel laitteen tunnus (alatunnus)
     * @return kirjoitettu tiedosto
     */
    fun write(
        context: Context,
        report: ServiceReport,
        deviceLabel: String = "",
    ): File {
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val canvas = page.canvas

        var y = MARGIN
        val title = Paint().apply {
            isAntiAlias = true
            textSize = 20f
            color = Color.parseColor("#0f172a")
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val heading = Paint().apply {
            isAntiAlias = true
            textSize = 13f
            color = Color.parseColor("#0f172a")
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val body = Paint().apply {
            isAntiAlias = true
            textSize = 11f
            color = Color.parseColor("#1e293b")
        }
        val small = Paint().apply {
            isAntiAlias = true
            textSize = 9f
            color = Color.parseColor("#64748b")
        }

        // Otsikko
        canvas.drawText("R1 Mittari - ${report.kind.label}raportti", MARGIN, y, title)
        y += 22f
        canvas.drawText("Päiväys: ${formatTime(report.startedAtMillis)}", MARGIN, y, body)
        y += 15f
        report.customer?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Asiakas: $it", MARGIN, y, body)
            y += 15f
        }
        report.device?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Laite / kohde: $it", MARGIN, y, body)
            y += 15f
        }
        canvas.drawText(
            "Kesto: ${formatDuration(report.durationMillis)}   Mittauspisteitä: ${report.points.size}",
            MARGIN,
            y,
            body,
        )
        y += 22f

        // Tulos
        val verdictPaint = Paint().apply {
            isAntiAlias = true
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = when (report.result.verdict) {
                Verdict.Pass -> Color.parseColor("#15803d")
                Verdict.Fail -> Color.parseColor("#dc2626")
                Verdict.Incomplete -> Color.parseColor("#c2410c")
            }
        }
        canvas.drawText(report.result.verdict.label, MARGIN, y, verdictPaint)
        y += 17f
        y = drawWrapped(canvas, report.result.summary, MARGIN, y, PAGE_WIDTH - MARGIN * 2, body)
        y += 10f

        // Mittausarvot
        canvas.drawText("Mittausarvot", MARGIN, y, heading)
        y += 16f
        for (metric in report.result.metrics) {
            canvas.drawText(
                "${metric.label}: ${formatValue(metric.value)} ${metric.unit}",
                MARGIN,
                y,
                body,
            )
            y += 15f
        }
        y += 6f

        // Huomautukset
        if (report.result.notes.isNotEmpty()) {
            canvas.drawText("Huomautukset", MARGIN, y, heading)
            y += 16f
            for (note in report.result.notes) {
                y = drawWrapped(canvas, "• $note", MARGIN, y, PAGE_WIDTH - MARGIN * 2, body)
                y += 3f
            }
            y += 6f
        }

        report.config.notes?.takeIf { it.isNotBlank() }?.let {
            canvas.drawText("Muistiinpanot", MARGIN, y, heading)
            y += 16f
            y = drawWrapped(canvas, it, MARGIN, y, PAGE_WIDTH - MARGIN * 2, body)
            y += 6f
        }

        // Käyrä
        if (report.points.size >= 2) {
            canvas.drawText("Paineen kulku (absoluuttipaine)", MARGIN, y, heading)
            y += 10f
            drawChart(canvas, report, MARGIN, y, PAGE_WIDTH - MARGIN * 2, 200f, small)
            y += 210f
        }

        // Alatunnus
        canvas.drawText(
            "R1 Mittari${if (deviceLabel.isNotBlank()) " · $deviceLabel" else ""} · " +
                "luotu ${formatTime(System.currentTimeMillis())}",
            MARGIN,
            PAGE_HEIGHT - MARGIN,
            small,
        )

        document.finishPage(page)

        val dir = File(context.filesDir, "reports").apply { mkdirs() }
        val file = File(dir, "${report.startedAtMillis}_${report.kind.name}_${report.shortId}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    /** Piirtää painekäyrän. */
    private fun drawChart(
        canvas: Canvas,
        report: ServiceReport,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        small: Paint,
    ) {
        val points = ReportCalculator.absoluteSeries(report.points, report.config)
        if (points.size < 2) return

        val frame = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = Color.parseColor("#cbd5e1")
        }
        canvas.drawRect(left, top, left + width, top + height, frame)

        val t0 = points.first().first.toDouble()
        val t1 = points.last().first.toDouble()
        val span = (t1 - t0).coerceAtLeast(1.0)
        val minP = points.minOf { it.second }
        val maxP = points.maxOf { it.second }
        val pSpan = (maxP - minP).coerceAtLeast(0.0001)

        val path = Path()
        points.forEachIndexed { index, (tMillis, pressure) ->
            val x = left + width * ((tMillis - t0) / span).toFloat()
            val y = top + height * (1f - ((pressure - minP) / pSpan).toFloat())
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        val line = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#2563eb")
        }
        canvas.drawPath(path, line)

        // Akselien arvot
        canvas.drawText(
            "${formatValue(maxP)} bar",
            left + 4f,
            top + 12f,
            small,
        )
        canvas.drawText(
            "${formatValue(minP)} bar",
            left + 4f,
            top + height - 6f,
            small,
        )
        canvas.drawText(
            "${formatDuration(report.durationMillis)}",
            left + width - 90f,
            top + height + 12f,
            small,
        )
    }

    /** Piirtää tekstin rivittäin ja palauttaa uuden y-koordinaatin. */
    private fun drawWrapped(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        paint: Paint,
    ): Float {
        var currentY = y
        var line = ""
        for (word in text.split(" ")) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line, x, currentY, paint)
                currentY += 15f
                line = word
            } else {
                line = candidate
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line, x, currentY, paint)
            currentY += 15f
        }
        return currentY
    }

    /** Muotoilee arvon. */
    private fun formatValue(value: Double): String =
        String.format(Locale.US, "%.3f", value)

    /** Aika-aikalehti. */
    private fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))

    /** Kesto tunneissa ja minuuteissa. */
    private fun formatDuration(millis: Long): String {
        val totalMinutes = millis / 60_000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "${hours} h ${minutes} min" else "${minutes} min"
    }
}
