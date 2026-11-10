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
 */
object AirflowCapacity {

    /** Ilman tiheys (kg/m³) lämpötilassa 20 °C. */
    const val AIR_DENSITY_KG_M3 = 1.2

    /** Ilman lämmökapasiteetti (kJ/(kg·K)). */
    const val AIR_CP_KJ_KG_K = 1.005

    /** Veden lämmökapasiteetti (kJ/(kg·K)). */
    const val WATER_CP_KJ_KG_K = 4.18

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
