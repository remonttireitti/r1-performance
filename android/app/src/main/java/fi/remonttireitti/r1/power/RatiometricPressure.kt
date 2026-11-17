package fi.remonttireitti.r1.power

import kotlin.math.abs

/**
 * Carel SPKT00B6P0 -lähettimen ratiometrinen muunnos.
 *
 * Lähetin antaa 10–90 % syöttöjännitteestä alueella 0–45 bar (gauge).
 * Anturin lähtö ja 5 V syöttö mitataan samalla 10 kΩ / 20 kΩ -jaolla
 * (kerroin 2/3), joten paine lasketaan jännitteiden suhteesta ja jako
 * supistuu pois.
 *
 * Sama kaava on firmwaressa (`firmware/pressure`). Tabletti käyttää
 * firmwaren laskemaa painetta sellaisenaan; tämä olio on kaavan
 * määritelmä ja nollauksen raja.
 */
object RatiometricPressure {

    /** Mittausalue, bar (gauge). */
    const val FULL_SCALE_BAR = 45.0

    /** Suhde, joka vastaa 0 bar (10 % syötöstä). */
    const val RATIO_AT_ZERO = 0.1

    /** Suhteen käyttöalue 10 % → 90 %. */
    const val RATIO_SPAN = 0.8

    /** Suhde alle tämän on irti tai oikosulku. */
    const val FAULT_RATIO_MIN = 0.05

    /** Suhde yli tämän on irti tai oikosulku. */
    const val FAULT_RATIO_MAX = 0.95

    /** Syöttöjännite on kelvollinen tästä ylöspäin, V. */
    const val SUPPLY_MIN_V = 4.5

    /** Syöttöjännite on kelvollinen tähän asti, V. */
    const val SUPPLY_MAX_V = 5.5

    /** Pienin näytettävä paine, bar. */
    const val CLAMP_MIN_BAR = -1.0

    /** Suurin näytettävä paine, bar. */
    const val CLAMP_MAX_BAR = 50.0

    /**
     * 10 kΩ ylhäällä, 20 kΩ maata vasten.
     *
     * ADC näkee 2/3 lähteen jännitteestä.
     */
    const val DIVIDER_GAIN = 2.0 / 3.0

    /**
     * Nollaus hyväksytään vain, kun korjaamaton lukema on näin lähellä
     * ilmanpainetta (0 bar gauge).
     */
    const val ZERO_ACCEPT_BAR = 0.5

    /**
     * Syöttöjännite ADC-nastan jännitteestä.
     *
     * Jako on sama kuin antureilla, joten syöttö on ADC-jännite / (2/3).
     */
    fun supplyVolts(adcVolts: Double): Double = adcVolts / DIVIDER_GAIN

    /**
     * Paine baareina (gauge) jännitesuhteesta.
     *
     * @param ratio anturin ja syötön ADC-jännitteiden suhde
     * @param offsetBar kalibrointikorjaus, bar (tehdas + ilmanpainenollaus)
     */
    fun barFromRatio(
        ratio: Double,
        fullScaleBar: Double = FULL_SCALE_BAR,
        ratioAtZero: Double = RATIO_AT_ZERO,
        ratioSpan: Double = RATIO_SPAN,
        offsetBar: Double = 0.0,
        clampMin: Double = CLAMP_MIN_BAR,
        clampMax: Double = CLAMP_MAX_BAR,
    ): Double {
        val raw = unclampedBar(ratio, fullScaleBar, ratioAtZero, ratioSpan, offsetBar)
        return raw.coerceIn(clampMin, clampMax)
    }

    /**
     * Paine ennen rajausta.
     *
     * Nollauksen ±0,5 bar -tarkistus tehdään tästä, jotta rajaus ei
     * peitä painetta, joka ei ole ilmanpaineessa.
     */
    fun unclampedBar(
        ratio: Double,
        fullScaleBar: Double = FULL_SCALE_BAR,
        ratioAtZero: Double = RATIO_AT_ZERO,
        ratioSpan: Double = RATIO_SPAN,
        offsetBar: Double = 0.0,
    ): Double = (ratio - ratioAtZero) / ratioSpan * fullScaleBar + offsetBar

    /** Onko suhde irti kytketyn tai oikosuljetun anturin alueella. */
    fun ratioFault(ratio: Double): Boolean = ratio < FAULT_RATIO_MIN || ratio > FAULT_RATIO_MAX

    /** Onko syöttöjännite sallitun alueen ulkopuolella. */
    fun supplyFault(volts: Double): Boolean = volts < SUPPLY_MIN_V || volts > SUPPLY_MAX_V

    /**
     * Kelpaako lukema ilmanpainenollaukseen.
     *
     * Tarkistus tehdään ennen tallennettua nollakorjausta, jotta vanha
     * korjaus ei estä uutta nollausta.
     */
    fun zeroAccepted(uncorrectedBar: Double): Boolean = abs(uncorrectedBar) <= ZERO_ACCEPT_BAR
}
