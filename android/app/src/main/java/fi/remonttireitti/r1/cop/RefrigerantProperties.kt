package fi.remonttireitti.r1.cop

/**
 * Kylmäaineen termodynamiikka: kylläis- ja ylikuumentilojen väliarvot.
 *
 * Taulukot ovat CoolPropista generoituja (katso tools/generate_refrigerant_tables.py).
 * Kaikki laskennat ovat SI-yksiköissä: paine Pa, lämpötila C, entalpia kJ/kg,
 * tiheys kg/m3.
 */
class RefrigerantProperties(private val tables: RefrigerantTables) {

    class UnknownFluidException(fluid: String) :
        IllegalArgumentException("Tuntematon kylmäaine: $fluid")

    private fun table(fluid: String): FluidTable =
        tables.fluids[fluid] ?: throw UnknownFluidException(fluid)

    /** Paineväli (bar abs) jossa kylmäaineen taulu on määritelty. */
    fun pressureRange(fluid: String): ClosedFloatingPointRange<Double> {
        val t = table(fluid)
        return (t.pBarAbs.first()..t.pBarAbs.last())
    }

    /**
     * Kyläis lämpötila annetulla paineella (bar abs).
     * @param bubble true = kuplaluvatus (neste), false = kastepisara (höyry)
     */
    fun saturationTemperature(fluid: String, pBarAbs: Double, bubble: Boolean): Double {
        val t = table(fluid)
        val index = indexForPressure(t, pBarAbs)
        val curve = if (bubble) t.bubbleC else t.dewC
        return curve[index]
    }

    /**
     * Paine (bar abs), jolla kylläistilän lämpö on annettu lämpö.
     *
     * Taulukko interpoloidaan lineaarisesti kahden pisteen välillä, jotta
     * lämpö saadaan käänteiseksi paineeksi ( sama logiikka kuin PC:ssa).
     *
     * @param fluid kylmäaine
     * @param temperatureC kylläislämpö (C)
     * @param bubble true = kuplaluvatus (neste), false = kastepisara (höyry)
     * @return paine (bar abs) tai null, jos lämpö on taulukon ulkopuolella
     */
    fun saturationPressureForTemperature(
        fluid: String,
        temperatureC: Double,
        bubble: Boolean,
    ): Double? {
        val t = table(fluid)
        val curve = if (bubble) t.bubbleC else t.dewC
        for (index in 0 until curve.size - 1) {
            val start = curve[index]
            val end = curve[index + 1]
            val inside = (temperatureC >= start && temperatureC <= end) ||
                (temperatureC <= start && temperatureC >= end)
            if (!inside) continue
            if (end == start) return t.pBarAbs[index]
            val ratio = (temperatureC - start) / (end - start)
            return t.pBarAbs[index] + ratio * (t.pBarAbs[index + 1] - t.pBarAbs[index])
        }
        return null
    }

    /** Höyryn entalpia kylläistilassa (kJ/kg). */
    fun saturatedVaporEnthalpy(fluid: String, pBarAbs: Double): Double {
        val t = table(fluid)
        return t.hVapKjKg[indexForPressure(t, pBarAbs)]
    }

    /** Nesteen entalpia kylläistilassa (kJ/kg). */
    fun saturatedLiquidEnthalpy(fluid: String, pBarAbs: Double): Double {
        val t = table(fluid)
        return t.hLiqKjKg[indexForPressure(t, pBarAbs)]
    }

    /** Höyryn tiheys kylläistilassa (kg/m3). */
    fun saturatedVaporDensity(fluid: String, pBarAbs: Double): Double {
        val t = table(fluid)
        return t.rhoVapKgM3[indexForPressure(t, pBarAbs)]
    }

    /**
     * Ylikuumen entalpia (kJ/kg).
     *
     * @param superheatC lämpötilaero kylläispisteeseen (C)
     */
    fun superheatedEnthalpy(fluid: String, pBarAbs: Double, superheatC: Double): Double {
        val t = table(fluid)
        val pi = indexForPressure(t, pBarAbs)
        val si = indexForSuperheat(t, superheatC)
        return t.hSuperKjKg[pi][si] ?: t.hVapKjKg[pi]
    }

    /** Ylikuumen tiheys (kg/m3). */
    fun superheatedDensity(fluid: String, pBarAbs: Double, superheatC: Double): Double {
        val t = table(fluid)
        val pi = indexForPressure(t, pBarAbs)
        val si = indexForSuperheat(t, superheatC)
        return t.rhoSuperKgM3[pi][si] ?: t.rhoVapKgM3[pi]
    }

    /**
     * Kylmäaineen massavirta (kg/s), joka vastaa mitatulle tilavirralle
     * kompressorin imuputkessa.
     *
     * @param volumetricFlowM3S tilavirta imuputkessa (m3/s)
     */
    fun massFlow(
        fluid: String,
        pSuctionBarAbs: Double,
        tSuctionC: Double,
        volumetricFlowM3S: Double,
    ): Double {
        val dew = saturationTemperature(fluid, pSuctionBarAbs, bubble = false)
        val superheat = tSuctionC - dew
        val rho = superheatedDensity(fluid, pSuctionBarAbs, superheat)
        return volumetricFlowM3S * rho
    }

    /**
     * Kylmäteho (kW) kompressorin entalpiamuutoksesta.
     *
     * Kylmäpiirissä kylmäaine imee lämpöä höyrystimen läpi ja luovuttaa
     * sitä lauhduttimessa. Höyrystimen läpi kulkiessaan kylmäaineen entalpia
     * laskee, joten kylmäteho on:
     *
     *   Q_kylmä = ṁ · (h₁ − h₄)
     *
     * jossa h₁ on imupuolen entalpia (ylikuuma höyry) ja h₄ höyrystimen
     * ulos menevän kylläisen nesteen entalpia.
     *
     * @param massFlowKgS kylmäaineen massavirta (kg/s)
     * @param h1KjKg imupuolen entalpia (kJ/kg)
     * @param h4KjKg höyrystimen ulos menevän kylmäaineen entalpia (kJ/kg)
     */
    fun refrigerationCapacity(massFlowKgS: Double, h1KjKg: Double, h4KjKg: Double): Double =
        massFlowKgS * (h1KjKg - h4KjKg)

    private fun indexForPressure(t: FluidTable, pBarAbs: Double): Int {
        if (pBarAbs <= t.pBarAbs.first()) return 0
        if (pBarAbs >= t.pBarAbs.last()) return t.pBarAbs.lastIndex
        // Tasavälinen taulu -> suora indeksointi.
        val step = t.pBarAbs[1] - t.pBarAbs[0]
        val raw = ((pBarAbs - t.pBarAbs.first()) / step).toInt()
        return raw.coerceIn(0, t.pBarAbs.lastIndex)
    }

    private fun indexForSuperheat(t: FluidTable, superheatC: Double): Int {
        if (superheatC <= t.superheatC.first()) return 0
        if (superheatC >= t.superheatC.last()) return t.superheatC.lastIndex
        for (i in 0 until t.superheatC.lastIndex) {
            if (superheatC <= t.superheatC[i + 1]) return i
        }
        return t.superheatC.lastIndex
    }
}
