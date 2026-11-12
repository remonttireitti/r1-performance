package fi.remonttireitti.r1.measurement

/**
 * Projektin käsinsyötetyt mittauspisteet.
 *
 * Web-käyttöliittymässä projektille voi tallentaa mittauspisteiden arvoja
 * käsin. Ne imeytyvät sovellukseen fallback-arvoiksi: arvoa käytetään vain,
 * kun mittarilta ei tule lukemaa. Käyttäjän sovellukseen syöttämä arvo
 * voittaa projektin arvon.
 *
 * @param sensors anturiarvoja täydentävät arvot
 * @param electricalPowerKw projektin sähköteho (kW)
 */
data class ProjectManualValues(
    val sensors: SensorSnapshot,
    val electricalPowerKw: Double?,
)

/**
 * Muuntaa projektin käsinsyötetyt arvot sovelluksen mittauspisteiksi.
 *
 * Avaimet ovat samat kuin verkkokäyttöliittymässä. Sähköteho on siellä
 * watteina, joten se jaetaan tuhannella.
 *
 * @param points projektin käsinsyötetyt arvot
 * @return arvot sovelluksen muotoon
 */
fun projectManualValues(points: Map<String, Double>): ProjectManualValues {
    if (points.isEmpty()) return ProjectManualValues(SensorSnapshot(), null)

    fun value(key: String): Double? = points[key]?.takeIf { it.isFinite() }

    val sensors = SensorSnapshot(
        pLowBarG = value("p_low_barg"),
        pHighBarG = value("p_high_barg"),
        tSuctionC = value("t_suction_c"),
        tDischargeC = value("t_discharge_c"),
        tLiquidC = value("t_liquid_c"),
        tCoilC = value("t_coil_c"),
        tExpansionOutC = value("t_expansion_out_c"),
        tSuctionLineC = value("t_suction_line_c"),
        evapInC = value("evap_in_c"),
        evapOutC = value("evap_out_c"),
        evapAirInC = value("evap_air_in_c"),
        evapAirOutC = value("evap_air_out_c"),
        evapCoilC = value("evap_coil_c"),
        condInC = value("cond_in_c"),
        condOutC = value("cond_out_c"),
        condAirInC = value("cond_air_in_c"),
        condAirOutC = value("cond_air_out_c"),
        condCoilC = value("cond_coil_c"),
        evapWaterFlowLpm = value("evap_flow"),
        condWaterFlowLpm = value("cond_flow"),
        evapAirFlowM3h = value("evap_airflow_m3h"),
        condAirFlowM3h = value("cond_airflow_m3h"),
        humidityPct = value("humidity_pct"),
        dewPointC = value("dew_point_c"),
    )
    val powerKw = value("electrical_power_w")?.let { it / 1000.0 }
    return ProjectManualValues(sensors, powerKw)
}
