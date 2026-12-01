package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.measurement.SensorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * bc-smartappiin lähetettävän datan muotoilun testit.
 *
 * Yksiköt ovat kriittisiä: bc-smartappi käsittelee paineet baareina (gauge)
 * ja tehon wateina. Väärä yksikkö tuottaa väärän COP-arvon raportissa.
 */
class R1PayloadMapperTest {

    private val sensors = SensorSnapshot(
        pLowBarG = 3.5,
        pHighBarG = 29.0,
        tSuctionC = 5.0,
        tDischargeC = 45.0,
        tLiquidC = 38.0,
    )

    @Test
    fun `maps sensor values to bc-smartapp field names`() {
        val payload = R1PayloadMapper.buildPayload(sensors, electricalPowerKw = 12.0, false)

        assertEquals(3.5, payload["p_low_barg"]!!, 1e-9)
        assertEquals(29.0, payload["p_high_barg"]!!, 1e-9)
        assertEquals(5.0, payload["t_suction_c"]!!, 1e-9)
        assertEquals(45.0, payload["t_discharge_c"]!!, 1e-9)
        assertEquals(38.0, payload["t_liquid_c"]!!, 1e-9)
    }

    @Test
    fun `converts electrical power from kW to W`() {
        val payload = R1PayloadMapper.buildPayload(sensors, electricalPowerKw = 12.5, true)

        // bc-smartappi odottaa watteina.
        assertEquals(12500.0, payload["electrical_power_w"]!!, 1e-6)
    }

    @Test
    fun `missing values are null not zero`() {
        val empty = SensorSnapshot()
        val payload = R1PayloadMapper.buildPayload(empty, electricalPowerKw = null, false)

        assertNull(payload["p_low_barg"])
        assertNull(payload["electrical_power_w"])
        // Avaimet ovat silti mukana, jotta UI osaa näyttää "ei mittausta".
        assertEquals(true, payload.containsKey("t_liquid_c"))
    }

    @Test
    fun `calculated map contains cop fields`() {
        val calculated = R1PayloadMapper.buildCalculated(null)
        assertNull(calculated["cop"])
        assertEquals(true, calculated.containsKey("cooling_capacity_kw"))
    }

    @Test
    fun `ilp indoor coil sensors are not sent to the cloud`() {
        val sensors = SensorSnapshot(
            pLowBarG = 3.5,
            ilpIndoorCoilStartC = 36.0,
            ilpIndoorCoilEndC = 37.0,
        )
        val payload = R1PayloadMapper.buildPayload(
            sensors = sensors,
            electricalPowerKw = null,
            supplyPhaseUsesThreeMeters = false,
            ilp = true,
        )

        // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät
        // kuulu ILP:n mittaukseen eivätkä lähetettävään näytteeseen.
        assertFalse(payload.containsKey("ilp_t7_indoor_coil_start_c"))
        assertFalse(payload.containsKey("ilp_t8_indoor_coil_end_c"))
    }

    @Test
    fun `indoor coil sensors are sent for other equipment types`() {
        val sensors = SensorSnapshot(
            pLowBarG = 3.5,
            ilpIndoorCoilStartC = 36.0,
            ilpIndoorCoilEndC = 37.0,
        )
        val payload = R1PayloadMapper.buildPayload(
            sensors = sensors,
            electricalPowerKw = null,
            supplyPhaseUsesThreeMeters = false,
        )

        // Muille laitetyypeille T7/T8 ovat normaaleja mittauspisteitä.
        assertEquals(36.0, payload["ilp_t7_indoor_coil_start_c"]!!, 1e-9)
        assertEquals(37.0, payload["ilp_t8_indoor_coil_end_c"]!!, 1e-9)
    }

    @Test
    fun `air humidity and capacities are sent to the cloud`() {
        val sensors = SensorSnapshot(
            evapAirInHumidityPct = 50.0,
            evapAirOutHumidityPct = 60.0,
            condAirInHumidityPct = 40.0,
            condAirOutHumidityPct = 45.0,
            evapAirInDewPointC = 9.5,
            condAirOutDewPointC = 18.4,
        )

        val payload = R1PayloadMapper.buildPayload(
            sensors = sensors,
            electricalPowerKw = 12.0,
            supplyPhaseUsesThreeMeters = false,
            evapCapacityKw = 7.3,
            condCapacityKw = -14.2,
        )

        assertEquals(50.0, payload["evap_air_humidity_in_pct"]!!, 1e-9)
        assertEquals(60.0, payload["evap_air_humidity_out_pct"]!!, 1e-9)
        assertEquals(40.0, payload["cond_air_humidity_in_pct"]!!, 1e-9)
        assertEquals(45.0, payload["cond_air_humidity_out_pct"]!!, 1e-9)
        assertEquals(9.5, payload["evap_air_dewpoint_in_c"]!!, 1e-9)
        assertEquals(18.4, payload["cond_air_dewpoint_out_c"]!!, 1e-9)
        assertEquals(7.3, payload["evap_air_capacity_kw"]!!, 1e-9)
        assertEquals(-14.2, payload["cond_air_capacity_kw"]!!, 1e-9)
    }

    @Test
    fun `water flow is sent with the web flow keys`() {
        // Verkko-UI lukee nestevirtaaman avaimilla evap_flow / cond_flow
        // (l/min). Ilman niitä vesipuolen lämpötehoa ei voi laskea.
        val sensors = SensorSnapshot(
            evapWaterFlowLpm = 12.5,
            condWaterFlowLpm = 11.0,
            evapAirFlowM3h = 3200.0,
        )

        val payload = R1PayloadMapper.buildPayload(
            sensors = sensors,
            electricalPowerKw = null,
            supplyPhaseUsesThreeMeters = false,
        )

        assertEquals(12.5, payload["evap_flow"]!!, 1e-9)
        assertEquals(11.0, payload["cond_flow"]!!, 1e-9)
        assertEquals(3200.0, payload["evap_airflow_m3h"]!!, 1e-9)
    }

    @Test
    fun `payload stays inside the cloud service key limit`() {
        // Pilvipalvelu hylkää yli 64 avaimen payloadit.
        val payload = R1PayloadMapper.buildPayload(
            sensors = SensorSnapshot(),
            electricalPowerKw = null,
            supplyPhaseUsesThreeMeters = false,
        )
        assertEquals(true, payload.size <= 64)
    }
}
