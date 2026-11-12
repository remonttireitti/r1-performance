package fi.remonttireitti.r1.legacy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import fi.remonttireitti.r1.schematic.HydronicAnchored
import fi.remonttireitti.r1.schematic.HydronicAnchoredCanvas
import fi.remonttireitti.r1.schematic.HydronicDrawing
import fi.remonttireitti.r1.schematic.HydronicLayoutInput
import fi.remonttireitti.r1.schematic.HydronicOptions
import fi.remonttireitti.r1.schematic.HydronicPoint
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
        val circuitsChanged = (anchoredHydronic(value) != null) != (anchoredHydronic(model) != null)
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
        val measuredHeight = (measuredWidth * contentHeight() / totalWidth()).toInt()
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val current = model
        val anchored = anchoredHydronic(current)
        val contentH = if (anchored == null) BASE_HEIGHT else max(BASE_HEIGHT, anchored.maxY + 92)
        // Lämmitys- ja keruupiiri voi ulottua kylmäpiirin ohi, joten kaavion
        // leveys lasketaan koko sisällön mukaan kuten PC-sovelluksessa.
        val minX = min(0.0, anchored?.minX ?: 0.0)
        val maxX = max(CANVAS_WIDTH, anchored?.maxX ?: 0.0)
        val totalW = maxX - minX
        if (width <= 0 || height <= 0) return

        fillPaint.color = BACKGROUND
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)

        val scale = min(width.toDouble() / totalW, height.toDouble() / contentH)
        if (scale <= 0.0) return

        canvas.save()
        canvas.translate(
            ((width - totalW * scale) / 2.0 - minX * scale).toFloat(),
            ((height - contentH * scale) / 2.0).toFloat(),
        )
        canvas.scale(scale.toFloat(), scale.toFloat())
        drawSchematic(canvas, current, anchored)
        anchored?.let { drawAnchoredHydronic(canvas, it, current) }
        canvas.restore()
    }

    /** Kaavion korkeus nykyisen sisällön mukaan. */
    private fun contentHeight(): Double {
        val anchored = anchoredHydronic(model)
        return if (anchored == null) BASE_HEIGHT else max(BASE_HEIGHT, anchored.maxY + 92)
    }

    /** Kaavion leveys nykyisen sisällön mukaan. */
    private fun totalWidth(): Double {
        val anchored = anchoredHydronic(model)
        return max(CANVAS_WIDTH, anchored?.maxX ?: 0.0) - min(0.0, anchored?.minX ?: 0.0)
    }

    /**
     * Lämmitys- ja kerupiirin kiinnitys kylmäainepiiriin.
     *
     * Sama politiikka kuin verkkokäyttöliittymässä ja PC-sovelluksessa:
     * lämmityspiiri on MLP:llä, ILP:llä ja PILP:llä, keruupiiri vain MLP:llä.
     *
     * @param value kaavion sisältö
     * @return piirustus tai null, jos piirejä ei ole
     */
    private fun anchoredHydronic(value: R1CircuitModel): HydronicDrawing? {
        val (heating, collection) = HydronicAnchored.policy(value.equipmentType)
        if (!heating && !collection) return null
        return HydronicAnchored.layout(
            HydronicLayoutInput(
                heating = heating,
                collection = collection,
                options = HydronicOptions.Default,
                evapOut = HydronicPoint(EVAP_X.toDouble() - 34, 348.0),
                evapIn = HydronicPoint(EVAP_X.toDouble() - 34, 292.0),
                evapFaceX = EVAP_X.toDouble(),
                condOut = HydronicPoint(COND_X.toDouble() + 170, 348.0),
                condIn = HydronicPoint(COND_X.toDouble() + 170, 292.0),
                condFaceX = COND_X.toDouble() + 136,
                heatingMedium = "VESI",
                collectionMedium = if (value.evapSide == "brine") "KERUULIUOS" else "VESI",
            ),
        )
    }

    /**
     * Piirtää lämmitys- ja keruupiirin kylmäainepiirin päälle.
     *
     * @param canvas piirtoalusta
     * @param drawing piirustus
     * @param m kaavion arvot
     */
    private fun drawAnchoredHydronic(canvas: Canvas, drawing: HydronicDrawing, m: R1CircuitModel) {
        val values = mapOf(
            "cond_out_c" to m.condPanel?.outValue,
            "cond_in_c" to m.condPanel?.inValue,
            "cond_flow" to m.condPanel?.flowValue,
            "evap_out_c" to m.evapPanel?.outValue,
            "evap_in_c" to m.evapPanel?.inValue,
            // Keruupiirin virtaama on liuksen virtaama, ei ilman.
            "evap_flow" to m.evapPanel?.flowValue?.takeIf { m.evapPanel?.flowUnit == "l/min" },
            "heat_circuit_flow" to m.condPanel?.flowValue,
            "dhw_supply_c" to null,
        )
        HydronicAnchoredCanvas.draw(canvas, drawing, values)
    }

    // ------------------------------------------------------------ piirros

    /**
     * Piirtää koko kaavion.
     *
     * @param canvas piirtoalusta
     * @param m kaavion arvot
     * @param anchored lämmitys- ja kerupiirin piirustus (null = piirejä ei ole)
     */
    private fun drawSchematic(canvas: Canvas, m: R1CircuitModel, anchored: HydronicDrawing?) {
        // Putkisto: imukaasu, kuumakaasu ja nestelinja.
        segment(canvas, 304f, PIPE_Y, COMP_X, PIPE_Y, LOW, 2f)
        segment(canvas, COMP_X + 72f, PIPE_Y, COND_X, PIPE_Y, HIGH, 2f)
        segment(canvas, COND_X + 68f, 396f, COND_X + 68f, BOTTOM_Y, LIQUID, 2f)
        segment(canvas, COND_X + 68f, BOTTOM_Y, 236f, BOTTOM_Y, LIQUID, 2f)
        segment(canvas, 236f, BOTTOM_Y, 236f, 396f, LIQUID, 2f)

        // Sivuputkien liitännät (höyrystin ja lauhdutin).
        segment(canvas, 134f, 292f, EVAP_X, 292f, LINE, 1.5f)
        segment(canvas, EVAP_X, 348f, 134f, 348f, LINE, 1.5f)
        segment(canvas, COND_X + 170f, 292f, COND_X + 136f, 292f, LINE, 1.5f)
        segment(canvas, COND_X + 136f, 348f, COND_X + 170f, 348f, LINE, 1.5f)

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
        // Kun lämmitys- tai kerupiiri on kiinnitetty lämpönvaihdimeen, sen puolen
        // lämpötilat näytetään piirin arvolaatikoissa.
        m.evapPanel?.let { sidePanel(canvas, 80f, it, anchored?.collection == true) }
        m.condPanel?.let { sidePanel(canvas, COND_X + 218f, it, anchored?.heating == true) }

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
     * @param owned true, kun puolen piiri on kiinnitetty lämpönvaihdimeen: silloin
     *   lämpötilat näytetään piirin arvolaatikoissa ja paneelissa on vain kennon lämpö
     */
    private fun sidePanel(canvas: Canvas, x: Float, panel: R1CircuitSidePanel, owned: Boolean = false) {
        val medium = when (panel.medium) {
            "water" -> "VESI"
            "glycol" -> "GLYKOLI"
            "brine" -> "KERUULIUOS"
            else -> "ILMA"
        }
        if (owned) {
            text(canvas, "KENNON LÄMPÖTILA", x, 376f, 8.5f, MUTED)
            text(
                canvas,
                panel.coilValue?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
                x,
                392f,
                if (panel.coilValue == null) 10f else 13f,
                if (panel.coilValue == null) MUTED else INK,
                mono = true,
            )
            return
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
        fillPaint.color = SURFACE
        canvas.drawRect(x - 63f, top, x + 63f, top + 35f, fillPaint)
        stroke(canvas, OUTLINE, 0.8f, x - 63f, top, x + 63f, top + 35f)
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
        fillPaint.color = SURFACE
        canvas.drawRect(x + 1f, y + 1f, x + 135f, y + 155f, fillPaint)
        stroke(canvas, OUTLINE, 1.15f, x + 1f, y + 1f, x + 135f, y + 155f)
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
        strokePath(canvas, OUTLINE, 1.15f)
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
        fillPaint.color = SURFACE
        canvas.drawCircle(x + 36f, y + 36f, 26f, fillPaint)
        strokeCircle(canvas, OUTLINE, 1.15f, x + 36f, y + 36f, 26f)
        path.reset()
        path.moveTo(x + 24f, y + 22f)
        path.lineTo(x + 52f, y + 36f)
        path.lineTo(x + 24f, y + 50f)
        path.close()
        strokePath(canvas, OUTLINE, 1.15f)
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
        fillPaint.color = SURFACE
        canvas.drawPath(path, fillPaint)
        strokePath(canvas, OUTLINE, 1.15f)

        path.reset()
        path.moveTo(x + 60f, y + 16f)
        path.lineTo(x + 34f, y + 26f)
        path.lineTo(x + 60f, y + 36f)
        path.close()
        canvas.drawPath(path, fillPaint)
        strokePath(canvas, OUTLINE, 1.15f)

        segment(canvas, x + 34f, y + 36f, x + 34f, y + 46f, OUTLINE, 1.15f)
        fillPaint.color = SURFACE
        canvas.drawCircle(x + 34f, y + 49f, 3.2f, fillPaint)
        strokeCircle(canvas, OUTLINE, 1.15f, x + 34f, y + 49f, 3.2f)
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
        val innerLabels = mutableListOf<Triple<Float, Float, String>>()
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
                innerLabels.add(Triple(innerLabel.first, innerLabel.second, "${saturation.toInt()}°"))
            }
            mark += step
        }

        // Neula: valkoinen viisari ja teemavärinen keskiympyrä.
        if (value != null) {
            val ratio = (value / max).coerceIn(0.0, 1.0)
            val tip = polar(cx, cy, radius - 16f, ratio)
            segment(canvas, cx, cy, tip.first, tip.second, INK, 1.5f)
        }
        fillPaint.color = accent
        canvas.drawCircle(cx, cy, 3.2f, fillPaint)
        strokeCircle(canvas, INK, 0.8f, cx, cy, 6.2f)

        // Asteikon sisällä olevat kyllästyslämpötilat piirretään viimeisenä ja
        // taustanvärillä korostettuna, jotta ne eivät sulaudu asteikkoviivoihin.
        innerLabels.forEach { (x, y, label) -> textHalo(canvas, label, x, y, 12f, MUTED) }

        // Arvo ja kyllästyslämpö: tumma laatikko ja ohut reunaviiva teemavärillä.
        fillPaint.color = READOUT
        canvas.drawRect(cx - 42f, cy + 12f, cx + 42f, cy + 35f, fillPaint)
        stroke(canvas, accent, 1f, cx - 42f, cy + 12f, cx + 42f, cy + 35f)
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
        fillPaint.color = SURFACE
        canvas.drawRect(cx - 126f, 378f, cx + 126f, 378f + boxHeight, fillPaint)
        stroke(canvas, OUTLINE, 0.8f, cx - 126f, 378f, cx + 126f, 378f + boxHeight)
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
        fillPaint.color = SURFACE
        canvas.drawCircle(x, dotY, 3.4f, fillPaint)
        strokeCircle(canvas, OUTLINE, 1.15f, x, dotY, 3.4f)
        stroke(canvas, tone, 1f, x - 43f, tagY, x + 43f, tagY + 30f)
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
     * Piirtää tekstin taustanvärillä korostettuna, jotta viivat eivät peitä lukemaa.
     */
    private fun textHalo(
        canvas: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
    ) {
        textPaint.textSize = size
        textPaint.typeface = sansBoldFont
        textPaint.textAlign = Paint.Align.CENTER
        val width = textPaint.measureText(value)
        fillPaint.color = BACKGROUND
        canvas.drawRect(x - width / 2f - 2f, y - size, x + width / 2f + 2f, y + size * 0.3f, fillPaint)
        text(canvas, value, x, y, size, color, bold = true)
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

        /**
         * Kaavion tumma teema (SCADA-tyylinen), sama kuin modernissa
         * sovelluksessa ja PC-sovelluksessa.
         */
        val INK = 0xFFFFFFFF.toInt()
        val BACKGROUND = 0xFF12151C.toInt()
        val SURFACE = 0xFF1C212B.toInt()
        val READOUT = 0xFF0F172A.toInt()
        val MUTED = 0xFFA0AAB8.toInt()
        val LINE = 0xFF475569.toInt()
        val OUTLINE = 0xFF64748B.toInt()
        val LOW = 0xFF38BDF8.toInt()
        val HIGH = 0xFFF97316.toInt()
        val LIQUID = 0xFFE0B252.toInt()
        val SUPPLY = 0xFFEF4444.toInt()
        val RETURN = 0xFF38BDF8.toInt()
    }
}
