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
 * | `t_suction_c` | Imuputken mitattu lämpötila, °C | Testo lämpötilaanturi |
 * | `t_discharge_c` | Kuumakaasun lämpötila, °C | Testo lämpötilaanturi |
 * | `t_liquid_c` | Nestelinjan lämpötila, °C | Testo lämpötilaanturi |
 * | `evap_in_c` / `evap_out_c` | Höyrystinpuolen lämmönvälttäjän lämpötilat | Testo |
 * | `cond_in_c` / `cond_out_c` | Lauhdutuspuolen lämmönvälttäjän lämpötilat | Testo |
 * | `evap_air_in_c` / `evap_air_out_c` | Höyrystinpuolen ilman lämpötilat | Testo |
 * | `cond_air_in_c` / `cond_air_out_c` | Lauhdutinpuolen ilman lämpötilat | Testo |
 * | `evap_air_humidity_*_pct` | Höyrystinpuolen ilman kosteus | Testo |
 * | `cond_air_humidity_*_pct` | Lauhdutinpuolen ilman kosteus | Testo |
 * | `evap_air_capacity_kw` | Höyrystinpuolen ilman lämpöteho | Laskenta |
 * | `cond_air_capacity_kw` | Lauhdutinpuolen ilman lämpöteho | Laskenta |
 * | `evap_flow` / `cond_flow` | Nestevirtaama, l/min | Testo Smart |
 * | `electrical_power_w` | Sähköteho, W | ESP32-mittasalkku tai Teston tehokanava |
 *
 * **Yksiköt ovat kriittisiä:** bc-smartappi käsittelee paineet baareina
 * (gauge) ja tehon wateina. Muu yksikkö tuottaa väärän COP-arvon.
 */
object R1PayloadMapper {

    /**
     * Lähetettävän näytteen yksikkökohtaiset avaimet.
     *
     * @param ilp onko kyseessä ILP-projekti; ILP:n sisäkennon lämpötila-
     *   antureita (T7/T8) ei ole, joten niitä ei lähetetä
     */
    fun buildPayload(
        sensors: SensorSnapshot,
        electricalPowerKw: Double?,
        supplyPhaseUsesThreeMeters: Boolean,
        electricalPhaseEstimate: Boolean = false,
        charge: fi.remonttireitti.r1.measurement.ScaleState? = null,
        evapCapacityKw: Double? = null,
        condCapacityKw: Double? = null,
        statusFields: Map<String, Double?> = emptyMap(),
        electrical: fi.remonttireitti.r1.measurement.ThreePhaseElectrical? = null,
        electricalSource: fi.remonttireitti.r1.measurement.ElectricalSource =
            fi.remonttireitti.r1.measurement.ElectricalSource.Esp32,
        electricalChannel: Int =
            fi.remonttireitti.r1.measurement.ThreePhaseElectrical.DEFAULT_SINGLE_PHASE_CHANNEL,
        ilp: Boolean = false,
    ): Map<String, Double?> = buildMap {
        put("p_low_barg", sensors.pLowBarG)
        put("p_high_barg", sensors.pHighBarG)
        // Alipaine ehdottomina millibaareina: verkko-UI lukee vacuum_mbar.
        put("vacuum_mbar", sensors.vacuumBarG?.let { (it + 1.01325) * 1000.0 })
        put("t_suction_c", sensors.tSuctionC)
        put("t_discharge_c", sensors.tDischargeC)
        put("t_liquid_c", sensors.tLiquidC)
        put("t_coil_c", sensors.tCoilC)
        // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät
        // kuulu ILP:n mittaukseen eivätkä lähetettävään näytteeseen.
        if (!ilp) {
            put("ilp_t7_indoor_coil_start_c", sensors.ilpIndoorCoilStartC)
            put("ilp_t8_indoor_coil_end_c", sensors.ilpIndoorCoilEndC)
        }
        put("ilp_outdoor_ambient_c", sensors.ilpOutdoorAmbientC)
        // Paisuntaventtiilin jälkeen mitattu lämpötila.
        put("t_expansion_out_c", sensors.tExpansionOutC)
        // Kummankin lämmönvaihtimen kennon lämpötila.
        put("evap_coil_c", sensors.evapCoilC)
        put("cond_coil_c", sensors.condCoilC)
        put("evap_in_c", sensors.evapInC)
        put("evap_out_c", sensors.evapOutC)
        put("cond_in_c", sensors.condInC)
        put("cond_out_c", sensors.condOutC)
        put("evap_air_in_c", sensors.evapAirInC)
        put("evap_air_out_c", sensors.evapAirOutC)
        put("cond_air_in_c", sensors.condAirInC)
        put("cond_air_out_c", sensors.condAirOutC)
        // Ilmanvirtaukset (pihtimittarista) ja kosteus.
        put("evap_airflow_m3h", sensors.evapAirFlowM3h)
        put("cond_airflow_m3h", sensors.condAirFlowM3h)
        // Nestevirtaama l/min: verkko-UI lukee tämän avaimen
        // (`evap_flow` / `cond_flow`) vesipuolen lämpötehon laskentaan.
        put("evap_flow", sensors.evapWaterFlowLpm)
        put("cond_flow", sensors.condWaterFlowLpm)
        put("humidity_pct", sensors.humidityPct)
        put("dew_point_c", sensors.dewPointC)
        // Ilmapuolen kosteus molemmilla puolilla (märän ilman entalpia).
        put("evap_air_humidity_in_pct", sensors.evapAirInHumidityPct)
        put("evap_air_humidity_out_pct", sensors.evapAirOutHumidityPct)
        put("cond_air_humidity_in_pct", sensors.condAirInHumidityPct)
        put("cond_air_humidity_out_pct", sensors.condAirOutHumidityPct)
        // Ilmapuolen kastepisteet.
        put("evap_air_dewpoint_in_c", sensors.evapAirInDewPointC)
        put("evap_air_dewpoint_out_c", sensors.evapAirOutDewPointC)
        put("cond_air_dewpoint_in_c", sensors.condAirInDewPointC)
        put("cond_air_dewpoint_out_c", sensors.condAirOutDewPointC)
        // Ilmapuolen lämpötehot (höyrystin ja lauhdutin).
        put("evap_air_capacity_kw", evapCapacityKw)
        put("cond_air_capacity_kw", condCapacityKw)
        // Sähköteho bc-smartapissa watteina.
        put("electrical_power_w", electricalPowerKw?.times(1000.0))
        // Sähkövirta, jännite ja tehokerroin (Teston yleismittarista).
        put("electrical_current_a", sensors.electricalCurrentA)
        put("electrical_voltage_v", sensors.electricalVoltageV)
        put("electrical_power_factor", sensors.electricalPowerFactor)
        // 1-vaihetilanteessa käytetään vaihekohtaista mittaria vain valitulta
        // kanavalta: silloin teho, virta, jännite ja tehokerroin ovat samasta
        // vaiheesta. 3-vaihetilanteessa vaiheet summataan eikä kanava vaikuta.
        if (electrical != null && electricalSource.measuresPhases && !supplyPhaseUsesThreeMeters) {
            put("electrical_current_a", electrical.channelCurrentA(electricalChannel))
            put("electrical_voltage_v", electrical.channelVoltageV(electricalChannel))
            put("electrical_power_factor", electrical.channelPowerFactor(electricalChannel))
            put("_status_electrical_channel", electricalChannel.toDouble())
        }
        // Sähkön lähde: 1 = ESP32, 2 = Testo, 3 = käsinsyötetty, 4 = Shelly.
        put("_status_electrical_source", electricalSourceCode(electricalPowerKw, electricalSource))
        // Vaihekohtaiset sähkölukemat. ESP32 ja Shelly mittaavat kaikki kolme
        // vaihetta erikseen; Teston pihtiamperimittari näkee vain yhden.
        if (electrical != null && electricalSource.measuresPhases) {
            put("electrical_l1_voltage_v", electrical.voltageL1)
            put("electrical_l2_voltage_v", electrical.voltageL2)
            put("electrical_l3_voltage_v", electrical.voltageL3)
            put("electrical_l1_current_a", electrical.currentL1)
            put("electrical_l2_current_a", electrical.currentL2)
            put("electrical_l3_current_a", electrical.currentL3)
            put("electrical_l1_power_w", electrical.powerL1Kw.times(1000.0))
            put("electrical_l2_power_w", electrical.powerL2Kw.times(1000.0))
            put("electrical_l3_power_w", electrical.powerL3Kw.times(1000.0))
            put("electrical_l1_power_factor", electrical.powerFactorL1)
            put("electrical_l2_power_factor", electrical.powerFactorL2)
            put("electrical_l3_power_factor", electrical.powerFactorL3)
            // Kokonaisvirta lähetetään vain, kun mittari mittaa sen suoraan.
            put("electrical_total_current_a", electrical.totalCurrentA)
        }
        // Sähköteho arvioitu yhdestä mitatusta vaiheesta (3-vaihe, Testo):
        // kokonaisteho on 3 × vaiheen teho (vaiheet oletetaan tasapainossa).
        if (electricalPhaseEstimate) put("_status_electrical_phase_estimate", 1.0)
        // Kylmäaineen määrä (vaaka) ja lisäykset.
        put("refrigerant_kg", charge?.netKg)
        put("scale_kg", charge?.weightKg)
        put("refrigerant_added_kg", charge?.addedKg)
        put("refrigerant_recovered_kg", charge?.recoveredKg)
        // Mittauspaikkojen arvot omilla avaimillaan (esim. t_suction_2_c).
        // Monipisteisessä kokoonpanossa sama tehtävä toistuu, joten arvoja
        // ei mahdu yhteen kenttään. Yksipiirisessä kokoonpanossa avaimet
        // ovat samoja kuin yllä, joten mitään ei muutu.
        putAll(sensors.slotValues)
        // Anturien tila (_status_*): verkko-UI näyttää näistä, mitkä anturit
        // ovat yhteydessä.
        putAll(statusFields)
    }

    /**
     * Sähkön lähdekoodi mittauspayloadiin.
     *
     * Koodit ovat samat kuin mittausasemassa: 1 = ESP32, 2 = Testo,
     * 3 = käsinsyötetty, 4 = Shelly. Ilman tehon lähdettä koodi on 0.
     *
     * @param powerKw mitattu sähköteho (kW)
     * @param source valittu lähde
     */
    private fun electricalSourceCode(
        powerKw: Double?,
        source: fi.remonttireitti.r1.measurement.ElectricalSource,
    ): Double = when {
        powerKw == null -> 0.0
        source == fi.remonttireitti.r1.measurement.ElectricalSource.Shelly -> 4.0
        source == fi.remonttireitti.r1.measurement.ElectricalSource.Esp32 -> 1.0
        source == fi.remonttireitti.r1.measurement.ElectricalSource.Testo -> 2.0
        source == fi.remonttireitti.r1.measurement.ElectricalSource.Manual -> 3.0
        else -> 0.0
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
