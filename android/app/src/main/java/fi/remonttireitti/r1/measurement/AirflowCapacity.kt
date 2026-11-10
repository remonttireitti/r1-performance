package fi.remonttireitti.r1.measurement

/**
 * Ilma- ja vesipuolen tehon laskenta.
 *
 * Pihtimittarilla (Testo 405i/510i) mitatusta ilman nopeudesta tai
 * tilavirtaudesta saadaan höyrystimen ja lauhduttimen lämpöteho:
 *
 *   Q = ṁ · cp · ΔT
 *
 * jossa
 *   ṁ = massavirta (kg/s)
 *   cp = lämmökapasiteetti (kJ/(kg·K))
 *   ΔT = lämpötilaero (K)
 *
 * Ilman tapauksessa massavirta lasketaan tilavirtaudesta ja ilman
 * tiheydestä; vesipuolella litra painaa noin kilogramman.
 *
 * Kun ilman sisään- ja ulospuolen **suhteellinen kosteus** tunnetaan, käytetään
 * märän ilman entalpiaeroa (kuiva ilma + vesihöyry), koska lämpöteho ei silloin
 * ole pelkkä lämpötilaero. Ilman kosteutta käytetään vanhaa ΔT-laskentaa.
 */
object AirflowCapacity {

    /** Ilman tiheys (kg/m³) lämpötilassa 20 °C. */
    const val AIR_DENSITY_KG_M3 = 1.2

    /** Ilman lämmökapasiteetti (kJ/(kg·K)). */
    const val AIR_CP_KJ_KG_K = 1.005

    /** Veden lämmökapasiteetti (kJ/(kg·K)). */
    const val WATER_CP_KJ_KG_K = 4.18

    /** Kuivan ilman kaasuvakio (J/(kg·K)). */
    const val DRY_AIR_GAS_CONSTANT_J_KG_K = 287.05

    /** Ilman standardpaine (hPa). */
    const val STANDARD_PRESSURE_HPA = 1013.25

    /** Veden aurun osuus molaarimassasta (0,62198). */
    const val WATER_VAPOUR_RATIO = 0.62198

    /** Veden höyrystymislämmö (kJ/kg) 0 °C:ssa. */
    const val WATER_VAPOUR_LATENT_HEAT_KJ_KG = 2501.0

    /** Veden höyrystymislämmön lämpötilakerroin (kJ/(kg·K)). */
    const val WATER_VAPOUR_LATENT_SLOPE = 1.86

    /**
     * Ilman kylläisyyskäyrä (Magnus): kylläisen ilman vesihöyrypaine.
     *
     * @param tC ilman lämpötila (°C)
     * @return kylläisen ilman vesihöyrypaine (hPa)
     */
    fun saturationVapourPressureHpa(tC: Double): Double {
        // Alle -45 °C Magnus kaava ei ole enää luotettava.
        if (tC < -45.0) return 0.0
        return 6.112 * Math.exp(17.62 * tC / (243.12 + tC))
    }

    /**
     * Ilman kosteussuhde (kg vettä / kg kuivaa ilmaa).
     *
     * @param relativeHumidityPct suhteellinen kosteus (%)
     * @param tC ilman lämpötila (°C)
     * @param pressureHpa ilmanpaine (hPa)
     */
    fun humidityRatio(
        relativeHumidityPct: Double,
        tC: Double,
        pressureHpa: Double = STANDARD_PRESSURE_HPA,
    ): Double {
        val phi = (relativeHumidityPct / 100.0).coerceIn(0.0, 1.0)
        val pWs = saturationVapourPressureHpa(tC)
        if (pWs <= 0.0) return 0.0
        val denominator = pressureHpa - phi * pWs
        if (denominator <= 0.0) return 0.0
        return WATER_VAPOUR_RATIO * phi * pWs / denominator
    }

    /**
     * Märän ilman entalpia (kJ/kg kuivaa ilmaa).
     *
     * @param tC ilman lämpötila (°C)
     * @param humidityRatio kosteussuhde (kg/kg)
     */
    fun moistAirEnthalpyKJPerKgDryAir(tC: Double, humidityRatio: Double): Double =
        AIR_CP_KJ_KG_K * tC +
            humidityRatio * (WATER_VAPOUR_LATENT_HEAT_KJ_KG + WATER_VAPOUR_LATENT_SLOPE * tC)

    /**
     * Ilmapuolen lämpöteho märän ilman entalpiasta (kW).
     *
     * Massavirta lasketaan **kuivan ilman** osuudesta sisäänpuolen
     * olosuhteissa, koska kuiva ilma ei muutu lämmönvaihdossa. Lämpöteho on
     * massavirran ja entalpiaeron tulo:
     *
     *   Q = ṁ_dry · (h_in − h_out)
     *
     * **Merkki:** positiivinen arvo tarkoittaa, että ilma jäähtyy (lämpöä
     * poistuu ilmasta = jäähdytys). Negatiivinen arvo tarkoittaa, että ilma
     * lämpiää (lämpöä siirtyy ilmaan = lauhdutus). Merkki on sama kuin
     * kuivan ilman laskennassa, jossa lämpötilaero lasketaan sisään - ulos.
     *
     * @param flowM3h ilman tilavirtaus (m³/h)
     * @param tInC ilman sisään tulo lämpötila (°C)
     * @param rhInPct ilman sisään tulo suhteellinen kosteus (%); null → ei tulosta
     * @param tOutC ilman ulos tulo lämpötila (°C)
     * @param rhOutPct ilman ulos tulo suhteellinen kosteus (%); null → ei tulosta
     * @param pressureHpa ilmanpaine (hPa)
     * @return lämpöteho (kW) tai null, jos kosteustieto puuttuu
     */
    fun moistAirCapacityKw(
        flowM3h: Double,
        tInC: Double,
        rhInPct: Double?,
        tOutC: Double,
        rhOutPct: Double?,
        pressureHpa: Double = STANDARD_PRESSURE_HPA,
    ): Double? {
        if (rhInPct == null || rhOutPct == null) return null

        val tInK = tInC + 273.15
        if (tInK <= 0.0) return null

        val phiIn = (rhInPct / 100.0).coerceIn(0.0, 1.0)
        val pWsInPa = saturationVapourPressureHpa(tInC) * 100.0
        val pDryInPa = pressureHpa * 100.0 - phiIn * pWsInPa
        if (pDryInPa <= 0.0) return null

        val volumeFlowM3s = flowM3h / 3600.0
        val massFlowDryKgS =
            pDryInPa * volumeFlowM3s / (DRY_AIR_GAS_CONSTANT_J_KG_K * tInK)

        val wIn = humidityRatio(rhInPct, tInC, pressureHpa)
        val wOut = humidityRatio(rhOutPct, tOutC, pressureHpa)
        val hIn = moistAirEnthalpyKJPerKgDryAir(tInC, wIn)
        val hOut = moistAirEnthalpyKJPerKgDryAir(tOutC, wOut)

        // kJ/kg · kg/s = kJ/s = kW
        return massFlowDryKgS * (hIn - hOut)
    }

    /**
     * Ilman tiheys (kg/m³), jossa kosteus on huomioitu.
     *
     * @param tC ilman lämpötila (°C)
     * @param rhPct suhteellinen kosteus (%); null → pelkkä kuivan ilman tiheys
     * @param pressureHpa ilmanpaine (hPa)
     */
    fun dryAirDensityKgM3(
        tC: Double,
        rhPct: Double?,
        pressureHpa: Double = STANDARD_PRESSURE_HPA,
    ): Double {
        if (rhPct == null) return AIR_DENSITY_KG_M3
        val tK = tC + 273.15
        if (tK <= 0.0) return AIR_DENSITY_KG_M3

        val phi = (rhPct / 100.0).coerceIn(0.0, 1.0)
        val pWsPa = saturationVapourPressureHpa(tC) * 100.0
        val pDryPa = pressureHpa * 100.0 - phi * pWsPa
        if (pDryPa <= 0.0) return AIR_DENSITY_KG_M3

        val densityDry = pDryPa / (DRY_AIR_GAS_CONSTANT_J_KG_K * tK)
        // Kokonaistiheys = kuivan ilman tiheys + vesihöyryn osuus.
        return densityDry * (1.0 + humidityRatio(rhPct, tC, pressureHpa))
    }

    /**
     * Ilman tilavirtaus (m³/h) nopeudesta ja kanavan poikkipinnasta.
     *
     * @param velocityMs ilman nopeus (m/s)
     * @param areaM2 kanavan poikkipinta (m²)
     */
    fun volumeFlowM3h(velocityMs: Double, areaM2: Double): Double =
        if (areaM2 <= 0.0) 0.0 else velocityMs * areaM2 * 3600.0

    /** Massavirta (kg/s) tilavirtaudesta ja tiheydestä. */
    fun massFlowKgS(volumeFlowM3h: Double, densityKgM3: Double): Double =
        volumeFlowM3h * densityKgM3 / 3600.0

    /** Lämpöteho (kW) massavirrasta, lämmökapasiteetista ja lämpötilaerosta. */
    fun capacityKw(massFlowKgS: Double, cpKjKgK: Double, deltaTK: Double): Double =
        massFlowKgS * cpKjKgK * deltaTK

    /**
     * Ilmapuolen lämpöteho (kW).
     *
     * @param flowM3h ilman tilavirtaus (m³/h)
     * @param deltaTC ilman lämpötilaero (K)
     */
    fun airCapacityKw(flowM3h: Double, deltaTC: Double): Double =
        capacityKw(
            massFlowKgS = massFlowKgS(flowM3h, AIR_DENSITY_KG_M3),
            cpKjKgK = AIR_CP_KJ_KG_K,
            deltaTK = deltaTC,
        )

    /**
     * Vesi- tai liuospuolen lämpöteho (kW).
     *
     * @param flowLpm nestevirtaus (l/min)
     * @param deltaTC lämpötilaero (K)
     */
    fun waterCapacityKw(flowLpm: Double, deltaTC: Double): Double =
        capacityKw(
            massFlowKgS = flowLpm / 60.0,
            cpKjKgK = WATER_CP_KJ_KG_K,
            deltaTK = deltaTC,
        )

    /** Hyötysuhde lämpötehon ja sähkötehon suhteena. */
    fun cop(capacityKw: Double?, powerKw: Double?): Double? {
        if (capacityKw == null || powerKw == null) return null
        if (powerKw <= 0.0) return null
        return capacityKw / powerKw
    }
}
