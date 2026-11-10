package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.cop.CopCalculator

/**
 * Muuntaa Androidin mittausarvot bc-smartappin odottamaan muotoon.
 *
 * ## Avainten vastaavuus
 *
 * | bc-smartapp | sisältää | Androidin lähde |
 * | --- | --- | --- |
 * | `p_low_barg` | Matalapaine, bar(g) | Testo matalapaineanturi |
 * | `p_high_barg` | Korkeapaine, bar(g) | Testo korkeapaineanturi |
 * | `t_suction_c` | Imukaasun lämpötila, °C | Testo lämpötilaanturi |
 * | `t_discharge_c` | Kuumakaasun lämpötila, °C | Testo lämpötilaanturi |
 * | `t_liquid_c` | Nestelinjan lämpötila, °C | Testo lämpötilaanturi |
 * | `electrical_power_w` | Sähköteho, W | ESP32-mittasalkku |
 *
 * **Yksiköt ovat kriittisiä:** bc-smartappi käsittelee paineet baareina
 * (gauge) ja tehon wateina. Muu yksikkö tuottaa väärän COP-arvon.
 */
object R1PayloadMapper {

    /** Lähetettävän näytteen yksikkökohtaiset avaimet. */
    fun buildPayload(
        sensors: SensorSnapshot,
        electricalPowerKw: Double?,
        supplyPhaseUsesThreeMeters: Boolean,
    ): Map<String, Double?> = buildMap {
        put("p_low_barg", sensors.pLowBarG)
        put("p_high_barg", sensors.pHighBarG)
        put("t_suction_c", sensors.tSuctionC)
        put("t_discharge_c", sensors.tDischargeC)
        put("t_liquid_c", sensors.tLiquidC)
        // Sähköteho bc-smartapissa watteina.
        put("electrical_power_w", electricalPowerKw?.times(1000.0))
    }

    /**
     * Laskennan tulokset bc-smartappin `calculated`-osioon.
     *
     * Kentät vastaavat bc-smartappin `R1Calculated`-tyyppiä:
     * evap_saturation_c, cond_saturation_c, pressure_ratio, superheat_c,
     * subcooling_c, evap_delta_c, cond_delta_c.
     */
    fun buildCalculated(result: CopCalculator.Result?): Map<String, Double?> = buildMap {
        if (result == null) {
            put("cooling_capacity_kw", null)
            put("cop", null)
            put("mass_flow_kg_s", null)
            put("superheat_c", null)
            put("subcooling_c", null)
            put("evap_saturation_c", null)
            put("cond_saturation_c", null)
            return@buildMap
        }

        put("cooling_capacity_kw", result.coolingCapacityKw)
        put("cop", result.cop)
        put("mass_flow_kg_s", result.massFlowKgS)
        put("superheat_c", result.superheatK)
        put("subcooling_c", result.subcoolingK)
        put("evap_saturation_c", result.evaporationTempC)
        put("cond_saturation_c", result.condensingTempC)
    }
}
