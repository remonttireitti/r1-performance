package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.measurement.SensorSnapshot
import org.junit.Assert.assertEquals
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
}
