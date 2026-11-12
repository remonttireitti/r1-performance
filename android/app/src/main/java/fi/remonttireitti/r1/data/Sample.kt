package fi.remonttireitti.r1.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Mittausnäyte.
 *
 * Tämä on sovelluksen sisäinen muoto, joka muunnetaan bc-smartappin
 * avainmuotoiseen payload-objektiin [R1PayloadMapper]-toiminnolla.
 */
@Serializable
data class Sample(
    @SerialName("recorded_at") val recordedAt: String,
    val refrigerant: RefrigerantSample,
    val electrical: ElectricalSample? = null,
    val calculated: CalculatedSample? = null,
    /** Kylmäaineen määrä (vaaka / lisäykset). */
    val charge: ChargeSample? = null,
    val flags: List<String> = emptyList(),
)

/** Kylmäaineen määrä ja muutokset. */
@Serializable
data class ChargeSample(
    /** Vaakan lukema (kg). */
    @SerialName("scale_kg") val scaleKg: Double? = null,
    /** Järjestelmässä oleva kylmäaine (kg). */
    @SerialName("net_kg") val netKg: Double? = null,
    /** Lisätty kylmäaine (kg). */
    @SerialName("added_kg") val addedKg: Double = 0.0,
    /** Talteenotettu kylmäaine (kg). */
    @SerialName("recovered_kg") val recoveredKg: Double = 0.0,
)

/** Kylmäpiirin mittausarvot. */
@Serializable
data class RefrigerantSample(
    /** Matalapaine, bar(g). Null, jos anturia ei ole. */
    @SerialName("p_low_barg") val pLowBarG: Double? = null,
    /** Korkeapaine, bar(g). Null, jos anturia ei ole. */
    @SerialName("p_high_barg") val pHighBarG: Double? = null,
    /** Imuputken mitattu lämpötila, °C. Null, jos anturia ei ole. */
    @SerialName("t_suction_c") val tSuctionC: Double? = null,
    /** Kuumakaasun lämpötila, °C. Null, jos anturia ei ole. */
    @SerialName("t_discharge_c") val tDischargeC: Double? = null,
    /** Nestelinjan lämpötila, °C. Null, jos anturia ei ole. */
    @SerialName("t_liquid_c") val tLiquidC: Double? = null,
)

/** Sähkömittauksen arvot. */
@Serializable
data class ElectricalSample(
    /** Kokonaispätöteho, kW. */
    @SerialName("power_kw") val powerKw: Double,
    @SerialName("voltage_l1") val voltageL1: Double,
    @SerialName("voltage_l2") val voltageL2: Double,
    @SerialName("voltage_l3") val voltageL3: Double,
    @SerialName("current_l1") val currentL1: Double,
    @SerialName("current_l2") val currentL2: Double,
    @SerialName("current_l3") val currentL3: Double,
    @SerialName("power_factor_l1") val powerFactorL1: Double,
    @SerialName("power_factor_l2") val powerFactorL2: Double,
    @SerialName("power_factor_l3") val powerFactorL3: Double,
    @SerialName("total_power_kw") val totalPowerKw: Double,
)

/** COP-laskennan tulokset. */
@Serializable
data class CalculatedSample(
    /** Kylmäteho, kW. */
    @SerialName("cooling_capacity_kw") val coolingCapacityKw: Double?,
    /** Hyötysuhde. */
    val cop: Double?,
    /** Tulistus, K (eli °C lämpötilaero). */
    @SerialName("superheat_k") val superheatK: Double?,
    /** Alijäähdytys, K. */
    @SerialName("subcooling_k") val subcoolingK: Double?,
    /** Kylmäaineen massavirta, kg/s. */
    @SerialName("mass_flow_kg_s") val massFlowKgS: Double?,
    /** Höyrystinpuolen lämpöteho (ilma- tai vesipuoli), kW. */
    @SerialName("evap_capacity_kw") val evapCapacityKw: Double? = null,
    /** Lauhdutinpuolen lämpöteho, kW. */
    @SerialName("cond_capacity_kw") val condCapacityKw: Double? = null,
    /** COP ilma-/vesipuolen lämpötehosta. */
    @SerialName("side_cop") val sideCop: Double? = null,
)
