package fi.remonttireitti.r1.measurement

/**
 * Käsin syötettävä mittauspiste.
 *
 * Käsinarvo täydentää anturin: arvoa käytetään vain, kun anturi ei lähetä
 * lukemaa. Anturin arvo on aina ensisijainen. Käsinarvo koskee vain tätä
 * analyysiä: sitä ei lähetetä pilveen eikä se kuulu trendiin.
 *
 * @param label mittauspisteen nimi
 * @param unit yksikkö
 * @param read lukee arvon tilan kentästä
 * @param apply asettaa arvon tilan kenttään
 */
enum class ManualSensorKey(
    val label: String,
    val unit: String,
    val read: (SensorSnapshot) -> Double?,
    val apply: (SensorSnapshot, Double?) -> SensorSnapshot,
) {
    LowPressure(
        "Matalapaine", "bar(g)",
        { it.pLowBarG },
        { s, v -> s.copy(pLowBarG = v) },
    ),
    HighPressure(
        "Korkeapaine", "bar(g)",
        { it.pHighBarG },
        { s, v -> s.copy(pHighBarG = v) },
    ),
    Suction(
        "Imuputki", "°C",
        { it.tSuctionC },
        { s, v -> s.copy(tSuctionC = v) },
    ),
    Discharge(
        "Kuumakaasu", "°C",
        { it.tDischargeC },
        { s, v -> s.copy(tDischargeC = v) },
    ),
    Liquid(
        "Nestelinja", "°C",
        { it.tLiquidC },
        { s, v -> s.copy(tLiquidC = v) },
    ),
    ExpansionOut(
        "TXV jälkeen", "°C",
        { it.tExpansionOutC },
        { s, v -> s.copy(tExpansionOutC = v) },
    ),
    IlpOutdoorAmbient(
        "ILP: ulkoilma", "°C",
        { it.ilpOutdoorAmbientC },
        { s, v -> s.copy(ilpOutdoorAmbientC = v) },
    ),
    EvapAirFlow(
        "Ilmamäärä (imupuoli)", "m³/h",
        { it.evapAirFlowM3h },
        { s, v -> s.copy(evapAirFlowM3h = v) },
    ),
    CondAirFlow(
        "Ilmamäärä (lauhdutuspuoli)", "m³/h",
        { it.condAirFlowM3h },
        { s, v -> s.copy(condAirFlowM3h = v) },
    ),
    EvapWaterFlow(
        "Nestevirtaus (imupuoli)", "l/min",
        { it.evapWaterFlowLpm },
        { s, v -> s.copy(evapWaterFlowLpm = v) },
    ),
    CondWaterFlow(
        "Nestevirtaus (lauhdutuspuoli)", "l/min",
        { it.condWaterFlowLpm },
        { s, v -> s.copy(condWaterFlowLpm = v) },
    ),
    ;

    /** Projektin manual_points-avain, sama kuin webissä ja PC:llä. */
    val payloadKey: String
        get() = when (this) {
            LowPressure -> "p_low_barg"
            HighPressure -> "p_high_barg"
            Suction -> "t_suction_c"
            Discharge -> "t_discharge_c"
            Liquid -> "t_liquid_c"
            ExpansionOut -> "t_expansion_out_c"
            IlpOutdoorAmbient -> "ilp_outdoor_ambient_c"
            EvapAirFlow -> "evap_airflow_m3h"
            CondAirFlow -> "cond_airflow_m3h"
            EvapWaterFlow -> "evap_flow"
            CondWaterFlow -> "cond_flow"
        }

    /**
     * Yhdistää mitatut ja käsin syötetyt arvot.
     *
     * Anturin arvo voittaa: käsinarvo täydentää vain sen, mitä anturi ei
     * lähetä.
     *
     * @param measured antureista saadut arvot
     * @param manual käsin syötetyt arvot
     * @return yhdistelmä
     */
    companion object {
        fun merge(measured: SensorSnapshot, manual: SensorSnapshot): SensorSnapshot =
            measured.mergeMissing(manual)
    }
}
