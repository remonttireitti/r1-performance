package fi.remonttireitti.r1.legacy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import fi.remonttireitti.r1.measurement.Hydronic
import fi.remonttireitti.r1.measurement.HydronicCircuit
import fi.remonttireitti.r1.measurement.HydronicSymbolKind
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Lämmönvaihtimen puolen mittausarvot (liuksen puolipaneeli).
 *
 * @param medium väliaine: water, glycol, brine tai air
 * @param inValue tulo (lämpötila)
 * @param outValue lähtö (lämpötila)
 * @param coilValue kennon lämpötila
 * @param flowValue virtaama
 * @param flowUnit virtaaman yksikkö
 * @param flowCaption virtaaman otsikko
 */
data class R1CircuitSidePanel(
    val medium: String = "water",
    val inValue: Double? = null,
    val outValue: Double? = null,
    val coilValue: Double? = null,
    val flowValue: Double? = null,
    val flowUnit: String = "l/min",
    val flowCaption: String = "VIRTAAMA",
)

/**
 * Kylmäpiirin piirikaavion arvot.
 *
 * Sama sisältö kuin modernissa sovelluksessa ja verkkokäyttöliittymässä:
 * paineet, lämpötilat, sähköteho, COP sekä lämmitys- ja kerupiirin
 * väliaineet. Puuttuvat arvot näkyvät kaaviossa tekstinä "ei mitattu".
 *
 * @param fluid kylmäaine
 * @param pLowBarG matalapaine (bar(g))
 * @param pHighBarG korkeapaine (bar(g))
 * @param tSuctionC imukaasun lämpötila (°C)
 * @param tDischargeC kuumakaasun lämpötila (°C)
 * @param tLiquidC nestelinjan lämpötila (°C)
 * @param tExpansionOutC paisuntaventtiilin jälkeen (°C)
 * @param electricalPowerKw sähköteho (kW)
 * @param electricalCurrentA mitattu vaihtovirtavirta (A)
 * @param threePhase onko syöttö kolmivaiheinen
 * @param electricalConnected onko sähkömittari yhteydessä
 * @param cop laskettu COP
 * @param coolingKw jäähdytysteho (kW)
 * @param heatingKw lämpöteho (kW)
 * @param evapSide höyrystinpuolen väliaine
 * @param condSide lauhdutinpuolen väliaine
 * @param equipmentType laitetyyppi (päätelee piirit)
 * @param heatingMode mitataanko lämmitystoimintoa
 * @param evapPanel höyrystinpuolen puolipaneeli
 * @param condPanel lauhdutinpuolen puolipaneeli
 * @param saturationAtGauge kyllästyslämpö paineelle (bar(g))
 */
data class R1CircuitModel(
    val fluid: String = "R410A",
    val pLowBarG: Double? = null,
    val pHighBarG: Double? = null,
    val tSuctionC: Double? = null,
    val tDischargeC: Double? = null,
    val tLiquidC: Double? = null,
    val tExpansionOutC: Double? = null,
    val electricalPowerKw: Double? = null,
    val electricalCurrentA: Double? = null,
    val threePhase: Boolean = true,
    val electricalConnected: Boolean = false,
    val cop: Double? = null,
    val coolingKw: Double? = null,
    val heatingKw: Double? = null,
    val evapSide: String = "air",
    val condSide: String = "water",
    val equipmentType: String? = null,
    val heatingMode: Boolean = false,
    val evapPanel: R1CircuitSidePanel? = null,
    val condPanel: R1CircuitSidePanel? = null,
    val saturationAtGauge: ((Double, Boolean) -> Double?)? = null,
    /** Laskettu kyllästyslämpötila imupaineesta (°C). */
    val evaporationTempC: Double? = null,
    /** Laskettu lauhdumislämpötila korkeapaineesta (°C). */
    val condensingTempC: Double? = null,
    /** Tulistus (K). */
    val superheatK: Double? = null,
    /** Alijäähdytys (K). */
    val subcoolingK: Double? = null,
)

/**
 * Jaetut kaaviotiedot prosessin sisällä.
 *
 * Mittausnäkymä päivittää tiedot kerran sekunnissa ja koko näkymä lukee
 * ne omasta näkymästään, joten kaavio pysyy molemmissa näissä ajassa.
 */
object R1CircuitState {
    /** Viimeisin kaavion sisältö. */
    @Volatile
    var model: R1CircuitModel = R1CircuitModel()
}

/**
 * Kylmäainepiirin piirikaavio vanhoille Android-laitteille.
 *
 * Sama vektoriporttaus kuin modernissa sovelluksessa ja PC-sovelluksessa:
 * kompressori, höyrystin, lauhdutin, paisuntaventtiili, virtasuunnat,
 * painemittarit, sähkömittari, anturitunnisteet sekä lämmitys- ja kerupiiri.
 *
 * Näkymä piirtää itse (Canvas + Paint), joten Composea ei tarvita.
 */
class R1CircuitView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    /** Piirrettävä sisältö. */
    private var model: R1CircuitModel = R1CircuitModel()

    /** Täyttääkö näkymä koko alueen (koko näkymä) vai säilyttääkö kuvasuhteen. */
    private var fill = false

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        strokeJoin = Paint.Join.MITER
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val path = Path()
    private val rect = RectF()

    private val sansFont: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sansBoldFont: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    private val monoFont: Typeface = Typeface.create("monospace", Typeface.NORMAL)
    private val monoBoldFont: Typeface = Typeface.create("monospace", Typeface.BOLD)

    /**
     * Asettaa piirrettävät arvot.
     *
     * @param value kaavion sisältö
     */
    fun update(value: R1CircuitModel) {
        val circuitsChanged = hydronicCircuits(value).size != hydronicCircuits(model).size
        model = value
        if (circuitsChanged) requestLayout()
        invalidate()
    }

    /**
     * Asettaa täyttämisen tilan.
     *
     * @param value true, kun näkymä täyttää koko alueen
     */
    fun setFill(value: Boolean) {
        fill = value
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val measuredWidth = MeasureSpec.getSize(widthMeasureSpec)
        if (fill) {
            // Koko näkymä täyttää alueen: sisältö keskitetään piirroksessa.
            setMeasuredDimension(
                resolveSize(measuredWidth, widthMeasureSpec),
                resolveSize(MeasureSpec.getSize(heightMeasureSpec), heightMeasureSpec),
            )
            return
        }
        // Kuvasuhde sama kuin modernissa sovelluksessa.
        val measuredHeight = (measuredWidth * contentHeight() / CANVAS_WIDTH).toInt()
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val current = model
        val circuits = hydronicCircuits(current)
        val contentH = BASE_HEIGHT + circuits.size * Hydronic.BLOCK_HEIGHT
        if (width <= 0 || height <= 0) return

        fillPaint.color = PAPER
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)

        val scale = min(width.toDouble() / CANVAS_WIDTH, height.toDouble() / contentH)
        if (scale <= 0.0) return

        canvas.save()
        canvas.translate(
            ((width - CANVAS_WIDTH * scale) / 2.0).toFloat(),
            ((height - contentH * scale) / 2.0).toFloat(),
        )
        canvas.scale(scale.toFloat(), scale.toFloat())
        drawSchematic(canvas, current)
        circuits.forEach { drawHydronic(canvas, it, BASE_HEIGHT) }
        canvas.restore()
    }

    /** Kaavion korkeus nykyisen sisällön mukaan. */
    private fun contentHeight(): Double {
        val circuits = hydronicCircuits(model)
        return BASE_HEIGHT + circuits.size * Hydronic.BLOCK_HEIGHT
    }

    /** Lämmitys- ja kerupiirit nykyisen sisällön mukaan. */
    private fun hydronicCircuits(value: R1CircuitModel): List<HydronicCircuit> =
        Hydronic.build(value.equipmentType, value.evapSide, value.condSide, CANVAS_WIDTH)

    // ------------------------------------------------------------ piirros

    /**
     * Piirtää koko kaavion.
     *
     * @param canvas piirtoalusta
     * @param m kaavion arvot
     */
    private fun drawSchematic(canvas: Canvas, m: R1CircuitModel) {
        // Putkisto: imukaasu, kuumakaasu ja nestelinja.
        segment(canvas, 304f, PIPE_Y, COMP_X, PIPE_Y, LOW, 2f)
        segment(canvas, COMP_X + 72f, PIPE_Y, COND_X, PIPE_Y, HIGH, 2f)
        segment(canvas, COND_X + 68f, 396f, COND_X + 68f, BOTTOM_Y, LIQUID, 2f)
        segment(canvas, COND_X + 68f, BOTTOM_Y, 236f, BOTTOM_Y, LIQUID, 2f)
        segment(canvas, 236f, BOTTOM_Y, 236f, 396f, LIQUID, 2f)

        // Sivuputkien liitännät (höyrystin ja lauhdutin).
        segment(canvas, 134f, 292f, EVAP_X, 292f, MUTED, 1.5f)
        segment(canvas, EVAP_X, 348f, 134f, 348f, MUTED, 1.5f)
        segment(canvas, COND_X + 170f, 292f, COND_X + 136f, 292f, MUTED, 1.5f)
        segment(canvas, COND_X + 136f, 348f, COND_X + 170f, 348f, MUTED, 1.5f)

        // Kierto- ja virtasuuntanuolet.
        arrow(canvas, 326f, PIPE_Y, LOW)
        arrow(canvas, COMP_X + 94f, PIPE_Y, HIGH)
        arrow(canvas, COND_X + 68f, BOTTOM_Y, LIQUID, left = true)

        // Höyrystin, kompressori, lauhdutin ja paisuntaventtiili.
        coil(canvas, EVAP_X, 240f, "Höyrystin")
        compressor(canvas, COMP_X, COMP_Y)
        coil(canvas, COND_X, 240f, "Lauhdutin")
        expansionValve(canvas, 468f, 468f)
        text(canvas, "TXV", 502f, 535f, 10f, MUTED)

        // Mittarit.
        gauge(canvas, 340f, 112f, "IMUPAINE", m.pLowBarG, high = false, m = m)
        gauge(canvas, 676f, 112f, "KORKEAPAINE", m.pHighBarG, high = true, m = m)

        // Anturitunnisteet.
        probe(canvas, "IMUPUTKI", m.tSuctionC, 388f, PIPE_Y, below = false)
        probe(canvas, "KUUMAKAASU", m.tDischargeC, 622f, PIPE_Y, below = false)
        probe(canvas, "NESTELINJA", m.tLiquidC, 578f, BOTTOM_Y, below = true)
        probe(canvas, "TXV JÄLKEEN", m.tExpansionOutC, 300f, BOTTOM_Y, below = true)

        // Sähkömittari.
        electrical(canvas, m)

        // Lämmönvaihtimien puolipaneelit: liousten lämpötilat ja virtaama.
        m.evapPanel?.let { sidePanel(canvas, 80f, it) }
        m.condPanel?.let { sidePanel(canvas, COND_X + 218f, it) }

        // Yläreunan teksti: kylmäaine ja yksiköt.
        text(canvas, "${m.fluid} · bar(g) / °C", 502f, 21f, 11f, MUTED, bold = true)

        // Lämmitystoiminnossa lämpöteho mitataan lauhduttimen puolelta.
        if (m.heatingMode) {
            text(canvas, "LÄMMITYSTOIMINTO", 502f, 40f, 11f, HIGH, bold = true)
            text(canvas, "Lämpöteho mitataan lauhduttimen puolelta", 502f, 57f, 9.5f, MUTED)
        }
    }

    /**
     * Piirtää lämmönvaihtimen puolen mittauspaneelin.
     *
     * @param canvas piirtoalusta
     * @param x paneelin keskipiste
     * @param panel puolen mittausarvot
     */
    private fun sidePanel(canvas: Canvas, x: Float, panel: R1CircuitSidePanel) {
        val medium = when (panel.medium) {
            "water" -> "VESI"
            "glycol" -> "GLYKOLI"
            "brine" -> "KERUULIUOS"
            else -> "ILMA"
        }
        text(canvas, medium, x, 247f, 10f, MUTED, bold = true)
        temperatureBox(canvas, x, "SISÄÄN", panel.inValue, 272f)
        temperatureBox(canvas, x, "ULOS", panel.outValue, 328f)
        text(canvas, "KENNON LÄMPÖTILA", x, 418f, 9.5f, MUTED)
        text(
            canvas,
            panel.coilValue?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
            x,
            434f,
            if (panel.coilValue == null) 10f else 14f,
            if (panel.coilValue == null) MUTED else INK,
            mono = true,
        )
        text(canvas, panel.flowCaption, x, 464f, 8.5f, MUTED)
        text(
            canvas,
            panel.flowValue?.let {
                "${fmt(it, if (panel.flowUnit == "m³/h") 0 else 1)} ${panel.flowUnit}"
            } ?: "ei mitattu",
            x,
            479f,
            if (panel.flowValue == null) 10f else 12f,
            if (panel.flowValue == null) MUTED else INK,
            mono = true,
        )
    }

    /**
     * Piirtää lämpötilalaatikon paneeliin.
     *
     * @param canvas piirtoalusta
     * @param x laatikon keskipiste
     * @param caption otsikko
     * @param value lämpötila
     * @param top laatikon yläreuna
     */
    private fun temperatureBox(canvas: Canvas, x: Float, caption: String, value: Double?, top: Float) {
        stroke(canvas, INK, 0.8f, x - 63f, top, x + 63f, top + 35f)
        text(canvas, caption, x, top + 13f, 9.5f, MUTED)
        text(
            canvas,
            value?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
            x,
            top + 29f,
            if (value == null) 10f else 14f,
            if (value == null) MUTED else INK,
            mono = true,
        )
    }

    /**
     * Piirtää kelkan (höyrystin tai lauhdutin).
     *
     * @param canvas piirtoalusta
     * @param x vasen reuna
     * @param y yläreuna
     * @param name otsikko
     */
    private fun coil(canvas: Canvas, x: Float, y: Float, name: String) {
        stroke(canvas, INK, 1.15f, x + 1f, y + 1f, x + 135f, y + 155f)
        path.reset()
        path.moveTo(x + 18f, y + 36f)
        path.lineTo(x + 118f, y + 36f)
        path.lineTo(x + 118f, y + 52f)
        path.lineTo(x + 18f, y + 52f)
        path.lineTo(x + 18f, y + 68f)
        path.lineTo(x + 118f, y + 68f)
        path.lineTo(x + 118f, y + 84f)
        path.lineTo(x + 18f, y + 84f)
        path.lineTo(x + 18f, y + 100f)
        path.lineTo(x + 118f, y + 100f)
        strokePath(canvas, INK, 1.15f)
        text(canvas, name, x + 68f, y + 23f, 11f, MUTED)
    }

    /**
     * Piirtää kompressorin.
     *
     * @param canvas piirtoalusta
     * @param x vasen reuna
     * @param y yläreuna
     */
    private fun compressor(canvas: Canvas, x: Float, y: Float) {
        fillPaint.color = PAPER
        canvas.drawCircle(x + 36f, y + 36f, 26f, fillPaint)
        strokeCircle(canvas, INK, 1.15f, x + 36f, y + 36f, 26f)
        path.reset()
        path.moveTo(x + 24f, y + 22f)
        path.lineTo(x + 52f, y + 36f)
        path.lineTo(x + 24f, y + 50f)
        path.close()
        strokePath(canvas, INK, 1.15f)
        text(canvas, "Kompressori", x + 36f, y + 87f, 10f, MUTED)
    }

    /**
     * Piirtää paisuntaventtiilin (TXV).
     *
     * @param canvas piirtoalusta
     * @param x vasen reuna
     * @param y yläreuna
     */
    private fun expansionValve(canvas: Canvas, x: Float, y: Float) {
        path.reset()
        path.moveTo(x + 8f, y + 16f)
        path.lineTo(x + 34f, y + 26f)
        path.lineTo(x + 8f, y + 36f)
        path.close()
        fillPaint.color = PAPER
        canvas.drawPath(path, fillPaint)
        strokePath(canvas, INK, 1.15f)

        path.reset()
        path.moveTo(x + 60f, y + 16f)
        path.lineTo(x + 34f, y + 26f)
        path.lineTo(x + 60f, y + 36f)
        path.close()
        canvas.drawPath(path, fillPaint)
        strokePath(canvas, INK, 1.15f)

        segment(canvas, x + 34f, y + 36f, x + 34f, y + 46f, INK, 1.15f)
        fillPaint.color = PAPER
        canvas.drawCircle(x + 34f, y + 49f, 3.2f, fillPaint)
        strokeCircle(canvas, INK, 1.15f, x + 34f, y + 49f, 3.2f)
    }

    /**
     * Piirtää painemittarin.
     *
     * @param canvas piirtoalusta
     * @param cx keskipiste x
     * @param cy keskipiste y
     * @param caption otsikko
     * @param value paine (bar(g))
     * @param high true, kun kyseessä on korkeapaine
     * @param m kaavion arvot
     */
    private fun gauge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        caption: String,
        value: Double?,
        high: Boolean,
        m: R1CircuitModel,
    ) {
        val accent = if (high) HIGH else LOW
        val max = if (high) 50.0 else 12.0
        val step = if (high) 10.0 else 2.0
        val radius = 68f

        text(canvas, caption, cx, cy - radius - 24f, 11f, MUTED, bold = true)

        // Kaaret.
        arc(canvas, cx, cy, radius, LINE, 1f)
        arc(canvas, cx, cy, radius - 10f, accent, 1f)

        // Asteikko.
        var mark = 0.0
        while (mark <= max + 0.001) {
            val ratio = mark / max
            val outer = polar(cx, cy, radius + 1f, ratio)
            val inner = polar(cx, cy, radius - 7f, ratio)
            segment(canvas, inner.first, inner.second, outer.first, outer.second, INK, 1f)
            val label = polar(cx, cy, radius + 13f, ratio)
            text(canvas, mark.toInt().toString(), label.first, label.second, 11f, INK)
            val saturation = m.saturationAtGauge?.invoke(mark, high)
            if (saturation != null && ratio > 0.08 && ratio < 0.92) {
                val innerLabel = polar(cx, cy, radius - 20f, ratio)
                text(canvas, "${saturation.toInt()}°", innerLabel.first, innerLabel.second, 9f, MUTED)
            }
            mark += step
        }

        // Neula.
        if (value != null) {
            val ratio = (value / max).coerceIn(0.0, 1.0)
            val tip = polar(cx, cy, radius - 16f, ratio)
            segment(canvas, cx, cy, tip.first, tip.second, INK, 1.5f)
        }
        fillPaint.color = INK
        canvas.drawCircle(cx, cy, 3.2f, fillPaint)
        strokeCircle(canvas, INK, 0.8f, cx, cy, 6.2f)

        // Arvo ja kyllästyslämpö.
        stroke(canvas, INK, 0.8f, cx - 42f, cy + 12f, cx + 42f, cy + 35f)
        text(
            canvas,
            value?.let { "${fmt(it, 2)} bar" } ?: "—",
            cx,
            cy + 24f,
            15f,
            INK,
            mono = true,
            bold = true,
        )
        // Laskettu kylmäaineen lämpötila paineen mukaan on referenssi, jonka
        // yläpuolella näkyy tulistus tai alijäähdytys.
        val reference = if (high) m.condensingTempC else m.evaporationTempC
        val derived = if (high) m.subcoolingK else m.superheatK
        text(
            canvas,
            (if (high) "LAUHDUMISLÄMPÖ " else "KYLLÄISLÄMPÖ ") + (reference?.let { "${fmt(it, 1)} °C" } ?: "—"),
            cx,
            cy + radius + 22f,
            10f,
            MUTED,
        )
        text(
            canvas,
            (if (high) "Alijäähdytys " else "Tulistus ") + (derived?.let { "${fmt(it, 1)} K" } ?: "—"),
            cx,
            cy + radius + 36f,
            10f,
            MUTED,
        )
    }

    /**
     * Piirtää sähkömittarin alueen.
     *
     * @param canvas piirtoalusta
     * @param m kaavion arvot
     */
    private fun electrical(canvas: Canvas, m: R1CircuitModel) {
        val cx = COMP_X + 36f
        val extra = m.electricalCurrentA != null
        val boxHeight = if (extra) 104f else 92f
        stroke(canvas, INK, 0.8f, cx - 126f, 378f, cx + 126f, 378f + boxHeight)
        text(canvas, "SÄHKÖ", cx, 387f, 11f, MUTED, bold = true)
        val kw = m.electricalPowerKw
        text(
            canvas,
            kw?.let { "${fmt(it, 2)} kW" } ?: "ei mitattu",
            cx,
            402f,
            13f,
            if (kw == null) MUTED else INK,
            mono = true,
        )
        var y = 416f
        m.electricalCurrentA?.let {
            text(canvas, "I ${fmt(it, 1)} A", cx, y, 12f, INK, mono = true)
            y += 13f
        }
        text(
            canvas,
            if (m.cop != null) "COP ${fmt(m.cop, 2)}" else "COP ei mitattu",
            cx,
            y,
            11f,
            if (m.cop == null) MUTED else INK,
            mono = true,
        )
        y += 13f
        text(
            canvas,
            if (m.coolingKw != null) "Jäähdytysteho ${fmt(m.coolingKw, 2)} kW" else "Jäähdytysteho ei mitattu",
            cx,
            y,
            11f,
            if (m.coolingKw == null) MUTED else INK,
            mono = true,
        )
        y += 13f
        text(
            canvas,
            if (m.heatingKw != null) "Lämpöteho ${fmt(m.heatingKw, 2)} kW" else "Lämpöteho ei mitattu",
            cx,
            y,
            11f,
            if (m.heatingKw == null) MUTED else INK,
            mono = true,
        )
        if (m.electricalConnected && m.threePhase) {
            text(canvas, "3 × vaiheen teho", cx, y + 13f, 10f, MUTED)
        }
    }

    /**
     * Piirtää anturitunnisteen.
     *
     * @param canvas piirtoalusta
     * @param label tunnisteen nimi
     * @param value arvo (null = ei mitattu)
     * @param x kiinnityskohta x
     * @param y kiinnityskohta y
     * @param below true, kun tunniste piirretään alaspäin
     */
    private fun probe(
        canvas: Canvas,
        label: String,
        value: Double?,
        x: Float,
        y: Float,
        below: Boolean,
    ) {
        val tagY = if (below) y + 22f else y - 62f
        val tone = if (below) LIQUID else LOW
        segment(canvas, x, y, x, if (below) tagY else tagY + 28f, tone, 1f)
        val dotY = if (below) y + 8f else y - 8f
        fillPaint.color = PAPER
        canvas.drawCircle(x, dotY, 3.4f, fillPaint)
        strokeCircle(canvas, INK, 1.15f, x, dotY, 3.4f)
        stroke(canvas, INK, 0.8f, x - 43f, tagY, x + 43f, tagY + 30f)
        text(canvas, label, x, tagY + 9f, 10f, MUTED)
        text(
            canvas,
            value?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
            x,
            tagY + 23f,
            if (value == null) 12f else 15f,
            if (value == null) MUTED else INK,
            mono = true,
        )
    }

    /**
     * Piirtää lämmitys- tai lähtevän piirin kylmäpiirin alalaidalle.
     *
     * @param canvas piirtoalusta
     * @param circuit piiri ja sen osien paikat
     * @param baseY kylmäpiirin alareunan koordinaatti
     */
    private fun drawHydronic(canvas: Canvas, circuit: HydronicCircuit, baseY: Double) {
        // Piirin taustavyöhyke.
        fillPaint.color = BAND
        rect.set(
            0f,
            (baseY + circuit.bandTop).toFloat(),
            circuit.width.toFloat(),
            (baseY + circuit.bandTop + circuit.bandHeight).toFloat(),
        )
        canvas.drawRoundRect(rect, 10f, 10f, fillPaint)

        text(
            canvas,
            circuit.title,
            (circuit.titleX + circuit.title.length * 3.2).toFloat(),
            (baseY + circuit.top).toFloat(),
            10f,
            INK,
            bold = true,
        )
        textLeft(
            canvas,
            circuit.medium,
            (circuit.titleX + circuit.title.length * 6.4 + 10).toFloat(),
            (baseY + circuit.top).toFloat(),
            9f,
            MUTED,
        )

        val supply = circuit.symbols.filter { it.line == "supply" }
        val returned = circuit.symbols.filter { it.line == "return" }
        val endX = circuit.supplyEndX
        val cornerX = max(endX - 14.0, circuit.supplyStartX + 60.0)

        // Lämmin lähtöputki: katkeaa osien kohdalla, jotta osat näkyvät.
        for (part in Hydronic.pipeSegments(circuit.supplyStartX, cornerX, supply)) {
            segment(
                canvas,
                part.first.toFloat(),
                (baseY + circuit.supplyY).toFloat(),
                part.second.toFloat(),
                (baseY + circuit.supplyY).toFloat(),
                SUPPLY,
                1.6f,
            )
        }
        corner(canvas, cornerX, baseY + circuit.supplyY, endX, baseY + circuit.returnY, 14.0, SUPPLY)

        // Viileä paluuputki.
        for (part in Hydronic.pipeSegments(circuit.returnStartX, cornerX, returned)) {
            segment(
                canvas,
                part.first.toFloat(),
                (baseY + circuit.returnY).toFloat(),
                part.second.toFloat(),
                (baseY + circuit.returnY).toFloat(),
                RETURN,
                1.6f,
            )
        }
        arrow(canvas, (cornerX - 8.0).toFloat(), (baseY + circuit.supplyY).toFloat(), SUPPLY)
        arrow(
            canvas,
            (circuit.returnStartX + 8.0).toFloat(),
            (baseY + circuit.returnY).toFloat(),
            RETURN,
            left = true,
        )
        textLeft(
            canvas,
            circuit.supplyLabel,
            circuit.supplyStartX.toFloat(),
            (baseY + circuit.supplyY - 12).toFloat(),
            8f,
            MUTED,
        )
        textLeft(
            canvas,
            circuit.returnLabel,
            circuit.returnStartX.toFloat(),
            (baseY + circuit.returnY - 12).toFloat(),
            8f,
            MUTED,
        )
        textLeft(
            canvas,
            circuit.endLabel,
            circuit.endLabelX.toFloat(),
            (baseY + circuit.supplyY + 3).toFloat(),
            9f,
            INK,
        )

        circuit.symbols.forEach { symbol ->
            canvas.save()
            canvas.translate(symbol.x.toFloat(), (baseY + symbol.y).toFloat())
            hydronicSymbol(canvas, symbol.kind)
            canvas.restore()
            text(
                canvas,
                symbol.label,
                (symbol.x + symbol.w / 2).toFloat(),
                (baseY + symbol.y + if (symbol.labelAbove) -6.0 else symbol.h + 12.0).toFloat(),
                8f,
                MUTED,
            )
        }
    }

    /**
     * Putken kaarre: vaakasuora osuus muuttuu pystyksi ja takaisin.
     */
    private fun corner(
        canvas: Canvas,
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        radius: Double,
        color: Int,
    ) {
        path.reset()
        path.moveTo(x1.toFloat(), y1.toFloat())
        path.quadTo(x2.toFloat(), y1.toFloat(), x2.toFloat(), (y1 + radius).toFloat())
        path.lineTo(x2.toFloat(), (y2 - radius).toFloat())
        path.quadTo(x2.toFloat(), y2.toFloat(), x1.toFloat(), y2.toFloat())
        strokePath(canvas, color, 1.6f)
    }

    /**
     * Piirtää piirin osan symbolin omassa koordinaatistossa.
     *
     * @param canvas piirtoalusta
     * @param kind osan laji
     */
    private fun hydronicSymbol(canvas: Canvas, kind: HydronicSymbolKind) {
        when (kind) {
            HydronicSymbolKind.CIRCULATION_PUMP -> {
                fillPaint.color = BAND
                canvas.drawCircle(19f, 19f, 16f, fillPaint)
                strokeCircle(canvas, INK, 1.15f, 19f, 19f, 16f)
                path.reset()
                path.moveTo(12f, 11f)
                path.lineTo(27f, 19f)
                path.lineTo(12f, 27f)
                path.close()
                strokePath(canvas, INK, 1.15f)
            }

            HydronicSymbolKind.THREE_WAY_VALVE -> {
                val bowtie = Path()
                bowtie.moveTo(4f, 7f)
                bowtie.lineTo(24f, 15f)
                bowtie.lineTo(4f, 23f)
                bowtie.close()
                bowtie.moveTo(44f, 7f)
                bowtie.lineTo(24f, 15f)
                bowtie.lineTo(44f, 23f)
                bowtie.close()
                fillPaint.color = BAND
                canvas.drawPath(bowtie, fillPaint)
                path.reset()
                path.addPath(bowtie)
                strokePath(canvas, INK, 1.15f)
                segment(canvas, 24f, 15f, 24f, 2f, INK, 1.15f)
                // Kolmas portti ylös ja sekoitussuunta.
                segment(canvas, 20f, 6f, 24f, 2f, INK, 1.15f)
                segment(canvas, 28f, 6f, 24f, 2f, INK, 1.15f)
            }

            HydronicSymbolKind.FLOW_RESISTANCE -> {
                val bowtie = Path()
                bowtie.moveTo(4f, 7f)
                bowtie.lineTo(24f, 15f)
                bowtie.lineTo(4f, 23f)
                bowtie.close()
                bowtie.moveTo(44f, 7f)
                bowtie.lineTo(24f, 15f)
                bowtie.lineTo(44f, 23f)
                bowtie.close()
                fillPaint.color = BAND
                canvas.drawPath(bowtie, fillPaint)
                path.reset()
                path.addPath(bowtie)
                strokePath(canvas, INK, 1.15f)
                segment(canvas, 8f, 24f, 40f, 6f, INK, 0.9f)
                segment(canvas, 40f, 6f, 33f, 8f, INK, 0.9f)
                segment(canvas, 40f, 6f, 38f, 12f, INK, 0.9f)
            }

            else -> {
                fillPaint.color = BAND
                rect.set(4f, 4f, 50f, 76f)
                canvas.drawRoundRect(rect, 23f, 23f, fillPaint)
                strokeRoundRect(canvas, INK, 1.15f, 4f, 4f, 50f, 76f, 23f)
                if (kind == HydronicSymbolKind.DHW_TANK) {
                    // Käyttöveden varaajassa on lämpöristukia.
                    segment(canvas, 6f, 34f, 48f, 34f, INK, 0.9f)
                    segment(canvas, 6f, 46f, 48f, 46f, INK, 0.9f)
                } else {
                    // Paisuntunesäiliössä on ilmakolmio.
                    segment(canvas, 6f, 26f, 48f, 26f, INK, 0.9f)
                }
            }
        }
    }

    // ------------------------------------------------------------ apurajat

    /**
     * Piirtää viivan.
     */
    private fun segment(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        color: Int,
        width: Float,
    ) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        canvas.drawLine(x1, y1, x2, y2, strokePaint)
    }

    /**
     * Piirtää virtasuuntanuolen.
     */
    private fun arrow(canvas: Canvas, x: Float, y: Float, color: Int, left: Boolean = false) {
        path.reset()
        path.moveTo(x + if (left) 5f else -5f, y - 3f)
        path.lineTo(x + if (left) -5f else 5f, y)
        path.lineTo(x + if (left) 5f else -5f, y + 3f)
        path.close()
        fillPaint.color = color
        canvas.drawPath(path, fillPaint)
    }

    /**
     * Piirtää mittarin kaaren (suora viiva asteikon päiden välillä).
     */
    private fun arc(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        width: Float,
    ) {
        val start = polar(cx, cy, radius, 0.0)
        val end = polar(cx, cy, radius, 1.0)
        segment(canvas, start.first, start.second, end.first, end.second, color, width)
    }

    /**
     * Kaaren piste (asteikon suunta).
     *
     * @param cx keskipiste x
     * @param cy keskipiste y
     * @param radius säde
     * @param ratio 0..1 (0 = alhaalla oikealla, 1 = ylhään vasemmalla)
     */
    private fun polar(cx: Float, cy: Float, radius: Float, ratio: Double): Pair<Float, Float> {
        val angle = (225.0 - 270.0 * ratio) * Math.PI / 180.0
        return Pair(
            (cx + radius * cos(angle)).toFloat(),
            (cy - radius * sin(angle)).toFloat(),
        )
    }

    /**
     * Piirtää tekstin (keskitetty).
     */
    private fun text(
        canvas: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        mono: Boolean = false,
        bold: Boolean = false,
    ) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.typeface = when {
            mono && bold -> monoBoldFont
            mono -> monoFont
            bold -> sansBoldFont
            else -> sansFont
        }
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(value, x, y, textPaint)
    }

    /**
     * Piirtää tekstin vasemman reunan mukaan.
     */
    private fun textLeft(
        canvas: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
    ) {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.typeface = sansFont
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(value, x, y, textPaint)
    }

    /**
     * Piirtää suorakulmion reunat.
     */
    private fun stroke(
        canvas: Canvas,
        color: Int,
        width: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        rect.set(left, top, right, bottom)
        canvas.drawRect(rect, strokePaint)
    }

    /**
     * Piirtää ympyrän reunat.
     */
    private fun strokeCircle(
        canvas: Canvas,
        color: Int,
        width: Float,
        cx: Float,
        cy: Float,
        radius: Float,
    ) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        canvas.drawCircle(cx, cy, radius, strokePaint)
    }

    /**
     * Piirtää pyöristetyn suorakulmion reunat.
     */
    private fun strokeRoundRect(
        canvas: Canvas,
        color: Int,
        width: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
    ) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        rect.set(left, top, right, bottom)
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    /**
     * Piirtää nykyisen polun reunat.
     */
    private fun strokePath(canvas: Canvas, color: Int, width: Float) {
        strokePaint.color = color
        strokePaint.strokeWidth = width
        canvas.drawPath(path, strokePaint)
    }

    /**
     * Muotoilee luvun suomalaisella desimaalipilkulla.
     */
    private fun fmt(value: Double, digits: Int): String {
        val safe = if (value.isFinite()) value else 0.0
        return String.format(Locale("fi", "FI"), "%.${digits}f", safe)
    }

    private companion object {
        /** Kaavion koordinaatiston leveys (sama kuin modernissa sovelluksessa). */
        const val CANVAS_WIDTH = 1004.0

        /** Kylmäpiirin osien korkeus ennen hydronisia vyöhykkeitä. */
        const val BASE_HEIGHT = 590.0

        const val EVAP_X = 168f
        const val COMP_X = 472f
        const val COND_X = 700f
        const val PIPE_Y = 318f
        const val BOTTOM_Y = 494f
        const val COMP_Y = 282f

        val INK = 0xFF24343C.toInt()
        val PAPER = 0xFFFBFAF7.toInt()
        val MUTED = 0xFF6A767C.toInt()
        val LINE = 0xFFCBD2D6.toInt()
        val LOW = 0xFF3D6F8A.toInt()
        val HIGH = 0xFF8F4D3A.toInt()
        val LIQUID = 0xFF8A6A32.toInt()
        val SUPPLY = 0xFFB4472F.toInt()
        val RETURN = 0xFF2F628F.toInt()
        val BAND = 0xFFEAF1F6.toInt()
    }
}
