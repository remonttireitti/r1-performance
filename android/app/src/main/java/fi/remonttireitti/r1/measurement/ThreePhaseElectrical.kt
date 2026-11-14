package fi.remonttireitti.r1.measurement

/**
 * Sähkömittauksen tulos.
 *
 * Yhteinen rakenne sekä BLE- että UDP-kuljetukselle, jotta mittausmoottori
 * ei välitä siitä, miten mittasalkun data on tullut perille.
 */
data class ThreePhaseElectrical(
    /** Kokonaispätöteho (kW). */
    val powerKw: Double,
    val voltageL1: Double,
    val voltageL2: Double,
    val voltageL3: Double,
    val currentL1: Double,
    val currentL2: Double,
    val currentL3: Double,
    val powerFactorL1: Double,
    val powerFactorL2: Double,
    val powerFactorL3: Double,
    val totalPowerKw: Double,
    /**
     * Kokonaisvirta (A), kun mittari mittaa sen suoraan.
     *
     * Shelly raportoi kokonaisvirran, ESP32-mittasalkku ei: siinä kokonaisvirta
     * jätetään nulliksi, jotta web ei näytä arvausta mitatun sijaan.
     */
    val totalCurrentA: Double? = null,
    /** Kertynyt energiamäärä (Wh). */
    val energyWh: Double,
    /** Vaihekohtaiset pätötehot (kW). */
    val powerL1Kw: Double = 0.0,
    val powerL2Kw: Double = 0.0,
    val powerL3Kw: Double = 0.0,
) {
    /**
     * Kompressorin sähköteho valitun syötön mukaan.
     *
     * 1-vaihetilassa käytetään vaiheen 1 pätötehoa, 3-vaihetilassa
     * firmwaren summaamaa kokonaistehoa.
     */
    fun effectivePowerKw(threePhase: Boolean): Double =
        if (threePhase) totalPowerKw else powerL1Kw
}
