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
 * @param electricalCurrentA projektin sähkövirta (A)
 * @param electricalVoltageV projektin jännite (V)
 * @param electricalPowerFactor projektin tehokerroin (cos φ)
 */
data class ProjectManualValues(
    val sensors: SensorSnapshot,
    val electricalPowerKw: Double?,
    val electricalCurrentA: Double? = null,
    val electricalVoltageV: Double? = null,
    val electricalPowerFactor: Double? = null,
)

/** Yksivaiheisen syötön oletusjännite (V). */
const val R1_VOLTAGE_SINGLE_PHASE = 230.0

/** Kolmivaiheisen syötön oletusjännite (V, vaiheiden väli). */
const val R1_VOLTAGE_THREE_PHASE = 400.0

/**
 * Kolmivaiheisen pätötehon kerroin.
 *
 * Kolmivaiheessa jännite on vaiheiden välinen (400 V), jolloin pätöteho on
 * P = √3 · U · I · cos φ. Yksivaiheessa riittää P = U · I · cos φ.
 */
const val R1_THREE_PHASE_FACTOR = 1.7320508

/**
 * Kolmivaiheisen syötön vaiheiden lukumäärä.
 *
 * Kun jännite on vaihejännite (230 V), kokonaisteho on kolmeen vaiheen summa:
 * P = 3 · U · I · cos φ. Kun jännite on vaiheiden välinen (400 V), käytetään
 * kerrointa √3.
 */
const val R1_PHASE_COUNT = 3.0

/**
 * Oletustehokerroin (cos φ), kun tehokerointia ei ole mitattu.
 *
 * Kompressorin ja sähkömoottorin tehokerroin on tyypillisesti 0,80–0,90,
 * joten 1,00 olisi liian optimistinen arvio.
 */
const val R1_POWER_FACTOR_DEFAULT = 0.85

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
        ilpIndoorCoilStartC = value("ilp_t7_indoor_coil_start_c"),
        ilpIndoorCoilEndC = value("ilp_t8_indoor_coil_end_c"),
        ilpOutdoorAmbientC = value("ilp_outdoor_ambient_c"),
        tExpansionOutC = value("t_expansion_out_c"),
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
    return ProjectManualValues(
        sensors = sensors,
        electricalPowerKw = powerKw,
        electricalCurrentA = value("electrical_current_a"),
        electricalVoltageV = value("electrical_voltage_v"),
        electricalPowerFactor = value("electrical_power_factor"),
    )
}
