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
     * 1-vaihetilassa käytetään valitun mittauskanavan pätötehoa, 3-vaihetilassa
     * firmwaren summaamaa kokonaistehoa.
     *
     * @param threePhase onko kyseessä 3-vaihesyöttö
     * @param channel 1-vaihetilanteessa käytettävä kanava (1 = L1, 2 = L2, 3 = L3)
     * @return teho (kW)
     */
    fun effectivePowerKw(threePhase: Boolean, channel: Int = 1): Double =
        if (threePhase) totalPowerKw else channelPowerKw(channel)

    /** Valitun kanavan pätöteho (kW). */
    fun channelPowerKw(channel: Int): Double = when (channel) {
        2 -> powerL2Kw
        3 -> powerL3Kw
        else -> powerL1Kw
    }

    /** Valitun kanavan jännite (V). */
    fun channelVoltageV(channel: Int): Double = when (channel) {
        2 -> voltageL2
        3 -> voltageL3
        else -> voltageL1
    }

    /** Valitun kanavan virta (A). */
    fun channelCurrentA(channel: Int): Double = when (channel) {
        2 -> currentL2
        3 -> currentL3
        else -> currentL1
    }

    /** Valitun kanavan tehokerroin (cos φ). */
    fun channelPowerFactor(channel: Int): Double = when (channel) {
        2 -> powerFactorL2
        3 -> powerFactorL3
        else -> powerFactorL1
    }

    companion object {
        /**
         * 1-vaihetilanteen oletuskanava.
         *
         * Shelly Pro 3EM mittaa vaiheet erikseen, mutta kompressori on
         * yleensä kytketty vaiheeseen C/L3, joten oletuksena luetaan kanava 3.
         */
        const val DEFAULT_SINGLE_PHASE_CHANNEL = 3
    }
}
