package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.RefrigerantProperties

/**
 * ILP-lämmityksen imupaineen arvio, sama kaava kuin verkossa (#393).
 *
 * Höyrystymislämpö on ulkoyksikön kennon (T3) lämpö minus 5 K.
 * Paine luetaan kylläisen höyryn taulukosta. Mitattu P2 voittaa.
 * Konetta seisoessa arviota ei näytetä (sama käyntiraja kuin #396).
 */
object IlpSuctionEstimate {

    /** Höyrystymislämpö on tämän verran T3-kennoa alempi (K). */
    const val EVAP_BELOW_OUTDOOR_COIL_K = 5.0

    const val ATMOSPHERE_BAR = 1.01325

    /** Ilmakehän kohina ei ole kytketty imupaineanturi. */
    const val ATMOSPHERIC_NOISE_BAR = 0.5

    /** Sama 20 % nimellistehosta kuin verkossa (#396). */
    const val COMPRESSOR_RUN_FRACTION = 0.2

    /** Käyntiraja ilman nimellistehoa, W. */
    const val MIN_ELECTRICAL_W = 50.0

    /**
     * Viimeisen 30 min huippusähkö (W), käytettäväksi käyntirajana kun
     * nimellistehoa ei ole tiedossa.
     */
    fun recentPeakElectricalW(history: List<HistoryPoint>, nowMs: Long = System.currentTimeMillis()): Double? {
        val cutoff = nowMs - 30L * 60_000L
        return history
            .mapNotNull { point ->
                if (point.tMillis < cutoff) null
                else point.electricalKw?.times(1000.0) ?: point.electricalW
            }
            .filter { it > MIN_ELECTRICAL_W }
            .maxOrNull()
    }

    fun circuitPressureUsable(barG: Double?): Boolean =
        barG != null && kotlin.math.abs(barG) >= ATMOSPHERIC_NOISE_BAR

    /**
     * Kompressori on sähköisesti seis: teho on enintään 20 % nimellistehosta
     * tai ilman nimellistehoa enintään 50 W.
     */
    fun electricallyIdle(powerKw: Double?, ratedPowerW: Double?): Boolean {
        if (powerKw == null || !powerKw.isFinite()) return false
        val floorW = if (ratedPowerW != null && ratedPowerW > 0.0) {
            ratedPowerW * COMPRESSOR_RUN_FRACTION
        } else {
            MIN_ELECTRICAL_W
        }
        // Vertaa kahden desimaalin kilowatteina, sama tarkkuus kuin näytössä
        // (0,94 kW · 20 % = 0,188 kW → 0,19 kW on seis).
        val powerCenti = kotlin.math.round(powerKw * 100.0)
        val floorCenti = kotlin.math.round(floorW / 10.0)
        return powerCenti <= floorCenti
    }

    /**
     * Imupaineen arvio bar(g), tai null jos arviota ei pidä näyttää.
     *
     * @param heating lämmitystila
     * @param defrosting sulatus
     * @param powerKw mitattu sähköteho
     * @param ratedPowerW kompressorin tai lämpöpumpun nimellissähkö (W)
     * @param measuredSecondBarG raaka P2 (lämmityksessä p_high)
     * @param coilC ulkoyksikön kenno T3 (°C)
     * @param refrigerant kylmäaine, esim. R410A
     * @param properties kylmäainetaulukot
     */
    fun estimatedSuctionBarG(
        heating: Boolean,
        defrosting: Boolean,
        powerKw: Double?,
        ratedPowerW: Double?,
        measuredSecondBarG: Double?,
        coilC: Double?,
        refrigerant: String?,
        properties: RefrigerantProperties,
    ): Double? {
        if (!heating || defrosting) return null
        if (electricallyIdle(powerKw, ratedPowerW)) return null
        if (circuitPressureUsable(measuredSecondBarG)) return null
        if (coilC == null || refrigerant.isNullOrBlank()) return null
        val target = coilC - EVAP_BELOW_OUTDOOR_COIL_K
        val barAbs = try {
            properties.saturationPressureForTemperature(refrigerant, target, bubble = false)
        } catch (_: RefrigerantProperties.UnknownFluidException) {
            null
        } ?: return null
        return barAbs - ATMOSPHERE_BAR
    }
}
