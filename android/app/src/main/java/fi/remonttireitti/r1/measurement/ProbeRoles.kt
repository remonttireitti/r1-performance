package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import kotlinx.serialization.Serializable

/**
 * Anturin rooli pilvessä: mittausavain, johon anturin arvo tallentuu.
 *
 * Laite on oman anturinsa roolin tietokanta: kun rooli vaihtuu sovelluksessa,
 * verkkokäyttöliittymä näyttää uuden roolin ilman sivun uudelleenlatausta.
 */
@Serializable
data class ProbeRoleReport(
    val model: String,
    val serial: String,
    val role: String,
)

/**
 * Anturiroolit lähetykseen.
 *
 * Jaettu molemmille sovellusversioille (moderni Compose-versio ja
 * Galaxy Tab 3 -legacyversio), jotta molemmat raportoivat samat roolit.
 */
object ProbeRoles {

    /**
     * Roolin mittausavain. Vain avaimet, jotka verkkokäyttöliittymä tuntee,
     * jotta rooli näkyy valikossa sellaisenaan. Null = ei omaa avainta.
     */
    fun payloadKey(role: ProbeRole): String? = when (role) {
        ProbeRole.None -> null
        ProbeRole.LowPressure -> "p_low_barg"
        ProbeRole.HighPressure -> "p_high_barg"
        ProbeRole.VacuumPressure -> "vacuum_mbar"
        ProbeRole.SuctionTemperature -> "t_suction_c"
        ProbeRole.DischargeTemperature -> "t_discharge_c"
        ProbeRole.LiquidTemperature -> "t_liquid_c"
        ProbeRole.CoilTemperature -> "t_coil_c"
        ProbeRole.IlpIndoorCoilStartTemperature -> "ilp_t7_indoor_coil_start_c"
        ProbeRole.IlpIndoorCoilEndTemperature -> "ilp_t8_indoor_coil_end_c"
        ProbeRole.IlpOutdoorAmbientTemperature -> "ilp_outdoor_ambient_c"
        ProbeRole.ExpansionOutTemperature -> "t_expansion_out_c"
        ProbeRole.EvapCoilTemperature -> "evap_coil_c"
        ProbeRole.CondCoilTemperature -> "cond_coil_c"
        ProbeRole.EvapInTemperature -> "evap_in_c"
        ProbeRole.EvapOutTemperature -> "evap_out_c"
        ProbeRole.EvapAirInTemperature -> "evap_air_in_c"
        ProbeRole.EvapAirOutTemperature -> "evap_air_out_c"
        ProbeRole.CondInTemperature -> "cond_in_c"
        ProbeRole.CondOutTemperature -> "cond_out_c"
        ProbeRole.CondAirInTemperature -> "cond_air_in_c"
        ProbeRole.CondAirOutTemperature -> "cond_air_out_c"
        ProbeRole.ElectricalPower -> "electrical_power_w"
        ProbeRole.ElectricalCurrent -> "electrical_current_a"
        ProbeRole.ElectricalVoltage -> "electrical_voltage_v"
        ProbeRole.ElectricalPowerFactor -> "electrical_power_factor"
        // Nopeus, virtaus, kosteus ja kastepiste eivät ole
        // verkkokäyttöliittymän mittausavaimia.
        else -> null
    }

    /**
     * Laitteen roolit lähetykseen: yksi rooli per anturi (malli + sarja).
     *
     * @param probes Testo Smart -anturit
     * @param roles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param slots kanavakohtaiset mittauspaikat (avain: `sarja#kanava`, arvo: paikan tunnus)
     * @param plan mittauskokoonpano, jonka perusteella paikat avataan
     */
    fun reports(
        probes: List<TestoLiveParser.ProbeChannel>,
        roles: Map<String, ProbeRole>,
        slots: Map<String, String> = emptyMap(),
        plan: MeasurementPlan? = null,
    ): List<ProbeRoleReport> {
        val result = mutableListOf<ProbeRoleReport>()
        val seen = mutableSetOf<String>()
        for (probe in probes) {
            for (channel in probe.channels) {
                if (channel.isBattery) continue
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                // Mittauspaikka määrää avaimen, kun kokoonpano on määritelty:
                // sama tehtävä toistuu usealla kompressorilla ja höyrystimellä.
                val slotId = slots[key]
                val slot = if (slotId != null) plan?.slotById(slotId) else null
                val payloadKey: String
                if (slot != null) {
                    payloadKey = slot.key
                } else {
                    val role = roles[key]
                        ?: SensorMapper.guessRole(probe, channel.name, channel.kind)
                        ?: continue
                    payloadKey = payloadKey(role) ?: continue
                }
                // Yksipiirisessä kokoonpanossa yksi raportti anturia kohti.
                // Monipisteessä jokaisella paikalla on oma avain, joten sama
                // anturi voi raportoida useita paikkoja.
                val seenKey = if (slot != null) "${probe.serial}|$payloadKey" else probe.serial
                if (!seen.add(seenKey)) continue
                result.add(ProbeRoleReport(probe.model, probe.serial, payloadKey))
            }
        }
        return result
    }
}
