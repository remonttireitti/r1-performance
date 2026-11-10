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
    val flags: List<String> = emptyList(),
)

/** Kylmäpiirin mittausarvot. */
@Serializable
data class RefrigerantSample(
    /** Matalapaine, bar(g). */
    @SerialName("p_low_barg") val pLowBarG: Double,
    /** Korkeapaine, bar(g). */
    @SerialName("p_high_barg") val pHighBarG: Double,
    /** Imukaasun lämpötila, °C. */
    @SerialName("t_suction_c") val tSuctionC: Double,
    /** Kuumakaasun lämpötila, °C. */
    @SerialName("t_discharge_c") val tDischargeC: Double,
    /** Nestelinjan lämpötila, °C. */
    @SerialName("t_liquid_c") val tLiquidC: Double,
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
)
