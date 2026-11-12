package fi.remonttireitti.r1.schematic

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.util.Locale

/**
 * Piirtää lämmitys- ja keruupiirin kiinnityksen Androidin Canvasille.
 *
 * Sama ulkoasu kuin verkkokäyttöliittymässä ja PC-sovelluksessa: putket,
 * virtasuunnat, osien symbolit ja mittausarvojen laatikot.
 *
 * Piirustus tehdään `android.graphics.Canvasille`, jotta sekä moderni
 * Compose-sovellus että vanha Galaxy Tab 3 -versio voivat käyttää sitä.
 */
object HydronicAnchoredCanvas {
    /**
     * Piirroksen värit (samat kuin PC-sovelluksessa).
     *
     * Tumma SCADA-tyylinen teema: tausta #12151C, laatikot #1C212B, pääteksti
     * valkoinen, lämmityspiirin meno punainen ja paluu sininen.
     */
    const val INK = 0xFFFFFFFF.toInt()
    const val SURFACE = 0xFF1C212B.toInt()
    const val MUTED = 0xFFA0AAB8.toInt()
    const val LINE = 0xFF475569.toInt()
    const val OUTLINE = 0xFF64748B.toInt()
    const val SUPPLY = 0xFFEF4444.toInt()
    const val RETURN = 0xFF38BDF8.toInt()
    const val FAINT = 0xFF64748B.toInt()

    private const val HAIR = 1.15f

    private val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sansBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)

    /**
     * Piirtää koko lämmitys- ja keruupiirin.
     *
     * @param canvas kohde
     * @param drawing piirustus
     * @param values arvolaatikkojen arvot avaimen mukaan
     * @param manual avaimet, joiden arvo on syötetty käsin
     */
    fun draw(
        canvas: Canvas,
        drawing: HydronicDrawing,
        values: Map<String, Double?> = emptyMap(),
        manual: Set<String> = emptySet(),
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        val rect = RectF()

        fun stroke(color: Int, width: Float, fill: Boolean = false) {
            paint.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
            paint.color = color
            paint.strokeWidth = width
            paint.strokeCap = Paint.Cap.SQUARE
            paint.strokeJoin = Paint.Join.MITER
        }

        fun line(x1: Double, y1: Double, x2: Double, y2: Double, color: Int, width: Float) {
            stroke(color, width)
            canvas.drawLine(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), paint)
        }

        fun shape(path: Path, color: Int, width: Float, fill: Boolean = false) {
            stroke(color, width, fill)
            canvas.drawPath(path, paint)
        }

        fun text(value: String, x: Double, y: Double, size: Double, color: Int, anchor: String, bold: Boolean = false) {
            paint.style = Paint.Style.FILL
            paint.color = color
            paint.textSize = size.toFloat()
            paint.typeface = if (bold) sansBold else sans
            paint.textAlign = when (anchor) {
                "middle" -> Paint.Align.CENTER
                "end" -> Paint.Align.RIGHT
                else -> Paint.Align.LEFT
            }
            canvas.drawText(value, x.toFloat(), y.toFloat(), paint)
        }

        // Putket.
        for (pipe in drawing.pipes) {
            line(pipe.x1, pipe.y1, pipe.x2, pipe.y2, if (pipe.tone == "supply") SUPPLY else RETURN, 1.6f)
        }

        // Virtasuunnat.
        for (arrow in drawing.arrows) {
            path.reset()
            when (arrow.dir) {
                "right" -> {
                    path.moveTo(-5f, -3.2f)
                    path.lineTo(4f, 0f)
                    path.lineTo(-5f, 3.2f)
                }
                "left" -> {
                    path.moveTo(5f, -3.2f)
                    path.lineTo(-4f, 0f)
                    path.lineTo(5f, 3.2f)
                }
                "down" -> {
                    path.moveTo(-3.2f, -5f)
                    path.lineTo(0f, 4f)
                    path.lineTo(3.2f, -5f)
                }
                else -> {
                    path.moveTo(-3.2f, 5f)
                    path.lineTo(0f, -4f)
                    path.lineTo(3.2f, 5f)
                }
            }
            path.close()
            canvas.save()
            canvas.translate(arrow.x.toFloat(), arrow.y.toFloat())
            shape(path, if (arrow.tone == "supply") SUPPLY else RETURN, 1f, fill = true)
            canvas.restore()
        }

        // Teet.
        for (joint in drawing.joints) {
            stroke(OUTLINE, 0.6f, fill = true)
            canvas.drawCircle(joint.x.toFloat(), joint.y.toFloat(), 3.4f, paint)
        }

        // Osien symbolit ja nimet.
        for (symbol in drawing.symbols) {
            canvas.save()
            canvas.translate(symbol.x.toFloat(), symbol.y.toFloat())
            glyph(canvas, symbol, path, paint, rect)
            canvas.restore()
            val lines = symbol.labelLines
            if (!lines.isNullOrEmpty()) {
                lines.forEachIndexed { index, line ->
                    text(line, symbol.labelX, symbol.labelY + index * 11, 8.0, MUTED, symbol.labelAnchor)
                }
            } else if (symbol.label.isNotEmpty()) {
                text(symbol.label, symbol.labelX, symbol.labelY, 8.5, MUTED, symbol.labelAnchor)
            }
        }

        // Mittausarvojen laatikot.
        for (box in drawing.boxes) {
            val value = values[box.key]
            rect.set(box.x.toFloat(), box.y.toFloat(), (box.x + box.w).toFloat(), (box.y + box.h).toFloat())
            paint.style = Paint.Style.FILL
            paint.color = SURFACE
            canvas.drawRect(rect, paint)
            paint.style = Paint.Style.STROKE
            paint.color = LINE
            paint.strokeWidth = 0.8f
            canvas.drawRect(rect, paint)
            val caption = if (manual.contains(box.key)) "${box.caption} · KÄSIN" else box.caption
            text(caption, box.x + box.w / 2, box.y + 13, 9.5, MUTED, "middle")
            val shown = value?.let { "${fmt(it)} ${box.unit}" } ?: "ei mitattu"
            text(shown, box.x + box.w / 2, box.y + 29, if (value == null) 10.0 else 14.0, if (value == null) FAINT else INK, "middle")
        }

        // Vapaat tekstit.
        for (item in drawing.texts) {
            text(item.text, item.x, item.y, item.size, if (item.size >= 10) MUTED else INK, item.anchor, item.weight >= 600)
        }
    }

    /**
     * Piirtää yhden piirin osan symbolin omassa koordinaatistossa.
     */
    private fun glyph(canvas: Canvas, symbol: AnchoredSymbol, path: Path, paint: Paint, rect: RectF) {
        val w = symbol.w
        val h = symbol.h
        fun hair(color: Int = OUTLINE, width: Float = HAIR) {
            paint.style = Paint.Style.STROKE
            paint.color = color
            paint.strokeWidth = width
            paint.strokeCap = Paint.Cap.BUTT
            paint.strokeJoin = Paint.Join.ROUND
        }
        fun fill(color: Int) {
            paint.style = Paint.Style.FILL
            paint.color = color
        }
        when (symbol.kind) {
            "circulation_pump" -> {
                val cx = w / 2
                val cy = h / 2
                fill(SURFACE)
                canvas.drawCircle(cx.toFloat(), cy.toFloat(), (w / 2 - 2).toFloat(), paint)
                hair()
                canvas.drawCircle(cx.toFloat(), cy.toFloat(), (w / 2 - 2).toFloat(), paint)
                canvas.save()
                if (symbol.facing == "left") {
                    canvas.translate(w.toFloat(), 0f)
                    canvas.scale(-1f, 1f)
                }
                path.reset()
                path.moveTo((cx - 7).toFloat(), (cy - 8).toFloat())
                path.lineTo((cx + 8).toFloat(), cy.toFloat())
                path.lineTo((cx - 7).toFloat(), (cy + 8).toFloat())
                path.close()
                hair()
                canvas.drawPath(path, paint)
                canvas.restore()
            }

            "three_way_valve" -> {
                val cx = w / 2
                val cy = h / 2
                path.reset()
                path.moveTo(2f, (cy - 9).toFloat())
                path.lineTo(cx.toFloat(), cy.toFloat())
                path.lineTo(2f, (cy + 9).toFloat())
                path.close()
                fill(SURFACE)
                hair()
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo((w - 2).toFloat(), (cy - 9).toFloat())
                path.lineTo(cx.toFloat(), cy.toFloat())
                path.lineTo((w - 2).toFloat(), (cy + 9).toFloat())
                path.close()
                fill(SURFACE)
                hair()
                canvas.drawPath(path, paint)
                hair()
                canvas.drawLine(cx.toFloat(), cy.toFloat(), cx.toFloat(), 1f, paint)
            }

            "flow_resistance" -> {
                val top = h / 2 - 11
                rect.set(1f, top.toFloat(), (w - 1).toFloat(), (top + 22).toFloat())
                fill(SURFACE)
                canvas.drawRect(rect, paint)
                hair()
                canvas.drawRect(rect, paint)
                val steps = 5
                val left = 10.0
                val right = w - 10
                val span = (right - left) / steps
                path.reset()
                path.moveTo(left.toFloat(), (h / 2).toFloat())
                for (i in 0 until steps) {
                    val x = left + span * (i + 0.5)
                    val y = h / 2 + if (i % 2 == 0) -6 else 6
                    path.lineTo(x.toFloat(), y.toFloat())
                }
                path.lineTo(right.toFloat(), (h / 2).toFloat())
                hair(width = 1.05f)
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo((w - 16).toFloat(), 5f)
                path.lineTo((w - 11).toFloat(), 2f)
                path.lineTo((w - 11).toFloat(), 8f)
                hair(width = 0.9f)
                canvas.drawPath(path, paint)
            }

            "heat_emitter" -> {
                rect.set(1f, 4f, (w - 1).toFloat(), (h - 4).toFloat())
                fill(SURFACE)
                canvas.drawRect(rect, paint)
                hair()
                canvas.drawRect(rect, paint)
                hair(width = 0.9f)
                for (ratio in listOf(0.28, 0.46, 0.64)) {
                    canvas.drawLine(
                        (w * ratio).toFloat(),
                        8f,
                        (w * ratio).toFloat(),
                        (h - 8).toFloat(),
                        paint,
                    )
                }
            }

            "ground_collector" -> {
                val mid = w / 2
                rect.set(3f, 8f, (w - 3).toFloat(), (h - 8).toFloat())
                fill(SURFACE)
                canvas.drawRect(rect, paint)
                hair()
                canvas.drawRect(rect, paint)
                path.reset()
                path.moveTo((mid - 7).toFloat(), 0f)
                path.lineTo((mid - 7).toFloat(), (h - 18).toFloat())
                path.lineTo((mid + 7).toFloat(), (h - 18).toFloat())
                path.lineTo((mid + 7).toFloat(), 0f)
                hair()
                canvas.drawPath(path, paint)
            }

            else -> {
                // Käyttöveden varaaja ja puskurivaraaja.
                rect.set(3f, 3f, (w - 3).toFloat(), (h - 3).toFloat())
                fill(SURFACE)
                canvas.drawRoundRect(rect, 10f, 10f, paint)
                hair()
                canvas.drawRoundRect(rect, 10f, 10f, paint)
                if (symbol.kind == "dhw_tank") {
                    if (symbol.dhwMode == "fresh_water_coil") {
                        path.reset()
                        path.moveTo((w - 3).toFloat(), (h - 12).toFloat())
                        path.lineTo((w - 16).toFloat(), (h - 12).toFloat())
                        path.lineTo((w - 16).toFloat(), (h * 0.8).toFloat())
                        path.lineTo(20f, (h * 0.8).toFloat())
                        path.lineTo(20f, (h * 0.65).toFloat())
                        path.lineTo((w - 20).toFloat(), (h * 0.65).toFloat())
                        path.lineTo((w - 20).toFloat(), (h * 0.5).toFloat())
                        path.lineTo(20f, (h * 0.5).toFloat())
                        path.lineTo(20f, (h * 0.35).toFloat())
                        path.lineTo((w - 16).toFloat(), (h * 0.35).toFloat())
                        path.lineTo((w - 16).toFloat(), 12f)
                        path.lineTo((w - 3).toFloat(), 12f)
                        hair(RETURN, 1.5f)
                        canvas.drawPath(path, paint)
                        hair(SUPPLY, 1.5f)
                        canvas.drawLine(3f, (h * 0.58).toFloat(), 10f, (h * 0.58).toFloat(), paint)
                        canvas.drawLine(3f, (h * 0.82).toFloat(), 10f, (h * 0.82).toFloat(), paint)
                    } else {
                        path.reset()
                        path.moveTo(3f, (h * 0.58).toFloat())
                        path.lineTo((w - 18).toFloat(), (h * 0.58).toFloat())
                        path.quadTo((w - 8).toFloat(), (h * 0.64).toFloat(), (w - 18).toFloat(), (h * 0.7).toFloat())
                        path.lineTo(18f, (h * 0.7).toFloat())
                        path.quadTo(8f, (h * 0.76).toFloat(), 18f, (h * 0.82).toFloat())
                        path.lineTo(3f, (h * 0.82).toFloat())
                        hair(SUPPLY, 1.5f)
                        canvas.drawPath(path, paint)
                        hair(RETURN, 1.5f)
                        canvas.drawLine((w - 3).toFloat(), 12f, (w - 12).toFloat(), 12f, paint)
                        canvas.drawLine((w - 3).toFloat(), (h - 12).toFloat(), (w - 12).toFloat(), (h - 12).toFloat(), paint)
                    }
                } else if (symbol.role == "buffer-four") {
                    hair(width = 0.9f)
                    canvas.drawLine(12f, (h * 0.72).toFloat(), (w - 12).toFloat(), (h * 0.72).toFloat(), paint)
                } else {
                    hair(width = 0.9f)
                    canvas.drawLine(8f, (h * 0.72).toFloat(), (w - 8).toFloat(), (h * 0.72).toFloat(), paint)
                }
            }
        }
    }

    /**
     * Muotoilee luvun suomalaisella desimaalipilkulla.
     *
     * @param value arvo
     * @return luku yhdellä desimaalilla
     */
    fun fmt(value: Double): String {
        val safe = if (value.isFinite()) value else 0.0
        return String.format(Locale("fi", "FI"), "%.1f", safe)
    }
}
