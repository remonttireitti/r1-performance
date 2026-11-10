package fi.remonttireitti.r1.cop

import fi.remonttireitti.r1.compressor.Compressor
import kotlin.math.exp
import kotlin.math.ln

/**
 * Kylmäaineen log p - h -kaavion pisteet.
 *
 * Kaavio piirtää kylmäaineen tilan kiertokierron:
 *   imukaasu -> paineistuma -> nestelinja -> ennen paisuntaventtiiliä
 *
 * Kaavion data generoidaan CoolPropista (ks. tools/generate_refrigerant_tables.py).
 */
object LogPhDiagram {

    /** Yksi piste log p - h -kaaviossa. */
    data class Point(
        /** Entalpia (kJ/kg). */
        val enthalpyKjKg: Double,
        /** Paine (bar abs). */
        val pressureBarAbs: Double,
        /** Onko piste kylläisviivalla (neste-höyry-raja). */
        val onSaturationCurve: Boolean,
        /** Vakiintunut tunnus: imukaasu, paineistuma, nestelinja tms. */
        val label: String? = null,
    )

    /**
     * Rakentaa kylläisviivan (neste-höyry-raja) ja ylikuumen käyrän.
     *
     * @param fluid kylmäaine
     * @param properties termodynamiikkataulukot
     */
    fun buildCurves(
        fluid: String,
        properties: RefrigerantProperties,
    ): List<Point> {
        val range = properties.pressureRange(fluid)
        val points = mutableListOf<Point>()

        // Kyylläisviiva: vasen puoli kylläinen neste, oikea kylläinen höyry.
        val steps = 60
        for (i in 0..steps) {
            val p = range.start + (range.endInclusive - range.start) * i / steps
            runCatching {
                val hLiq = properties.saturatedLiquidEnthalpy(fluid, p)
                val hVap = properties.saturatedVaporEnthalpy(fluid, p)
                points += Point(hLiq, p, onSaturationCurve = true)
                points += Point(hVap, p, onSaturationCurve = true)
            }
        }

        // Ylikuumen käyrä: paineesta riippuva lämpötila ylikuuma höyry.
        for (i in 0..steps) {
            val p = range.start + (range.endInclusive - range.start) * i / steps
            runCatching {
                val h = properties.superheatedEnthalpy(fluid, p, 10.0)
                points += Point(h, p, onSaturationCurve = false)
            }
        }

        return points
    }

    /**
     * Muuntaa mitatun tilan pisteeksi log p - h -kaavioon.
     *
     * @param fluid kylmäaine
     * @param pBarAbs paine (bar abs)
     * @param tC lämpötila (C)
     * @param superheated onko tila ylikuuma (muuten kylläinen)
     */
    fun statePoint(
        fluid: String,
        properties: RefrigerantProperties,
        pBarAbs: Double,
        tC: Double,
        superheated: Boolean,
    ): Point? = runCatching {
        if (!superheated) {
            val bubble = properties.saturationTemperature(fluid, pBarAbs, bubble = true)
            val dew = properties.saturationTemperature(fluid, pBarAbs, bubble = false)
            val h = if (tC <= dew) {
                properties.saturatedLiquidEnthalpy(fluid, pBarAbs)
            } else {
                properties.saturatedVaporEnthalpy(fluid, pBarAbs)
            }
            Point(h, pBarAbs, onSaturationCurve = true)
        } else {
            val dew = properties.saturationTemperature(fluid, pBarAbs, bubble = false)
            val h = properties.superheatedEnthalpy(fluid, pBarAbs, tC - dew)
            Point(h, pBarAbs, onSaturationCurve = false)
        }
    }.getOrNull()

    /** Muuntaa (p, h)-pisteen näytön koordinaateiksi log-akseleilla. */
    fun toLogAxis(pressureBarAbs: Double, hMin: Double, hMax: Double): Pair<Double, Double> {
        val pLog = ln(pressureBarAbs.coerceAtLeast(0.1))
        val hRange = (hMax - hMin).takeIf { it > 0 } ?: 1.0
        return pLog to ((hMin) / hRange)
    }
}
