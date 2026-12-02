package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anturien tilan (_status_*) muotoilun testit.
 *
 * Verkkosivun R1-terminaali näyttää näistä, mitkä anturit ovat yhteydessä.
 * Laitteen ohjelmisto ei lähetä näitä tietoja, joten ne lasetaan Androidissa
 * käyttäjän antamista kanavarooleista.
 */
class SensorStatusTest {

    private val sensors = SensorSnapshot(
        pLowBarG = 3.5,
        pHighBarG = 29.0,
        tSuctionC = 5.0,
        evapAirInC = 18.0,
    )

    private val roles = mapOf(
        "A#1" to ProbeRole.LowPressure,
        "A#2" to ProbeRole.HighPressure,
        "A#3" to ProbeRole.SuctionTemperature,
        "A#4" to ProbeRole.EvapAirInTemperature,
    )

    @Test
    fun `counts connected and total sensors per group`() {
        val fields = SensorStatus.buildStatusFields(
            channelRoles = roles,
            sensors = sensors,
            electricalConnected = false,
            electricalEnabled = true,
        )

        assertEquals(2.0, fields["_status_pressure_connected"]!!, 1e-9)
        assertEquals(2.0, fields["_status_pressure_total"]!!, 1e-9)
        assertEquals(1.0, fields["_status_refrigerant_temp_connected"]!!, 1e-9)
        assertEquals(1.0, fields["_status_refrigerant_temp_total"]!!, 1e-9)
        assertEquals(1.0, fields["_status_air_temp_connected"]!!, 1e-9)
        assertEquals(1.0, fields["_status_air_temp_total"]!!, 1e-9)
    }

    @Test
    fun `channel without value is not connected`() {
        val partial = mapOf(
            "A#1" to ProbeRole.LowPressure,
            "A#2" to ProbeRole.HighPressure,
            // Imukaasun anturi ei ole yhteydessä: arvoa ei ole.
            "A#3" to ProbeRole.SuctionTemperature,
        )

        val fields = SensorStatus.buildStatusFields(
            channelRoles = partial,
            sensors = SensorSnapshot(pLowBarG = 3.5, pHighBarG = 29.0),
            electricalConnected = false,
            electricalEnabled = true,
        )

        assertEquals(2.0, fields["_status_pressure_connected"]!!, 1e-9)
        assertEquals(0.0, fields["_status_refrigerant_temp_connected"]!!, 1e-9)
        assertEquals(1.0, fields["_status_refrigerant_temp_total"]!!, 1e-9)
    }

    @Test
    fun `group without roles is not sent at all`() {
        val fields = SensorStatus.buildStatusFields(
            channelRoles = mapOf("A#1" to ProbeRole.LowPressure),
            sensors = sensors,
            electricalConnected = false,
            electricalEnabled = true,
        )

        // Ilman rooleja ei tiedetä, onko kyseessä ollut antureita lainkaan.
        // Verkko-UI näyttää silloin "Ei anturitietoa" eikä väärää "Ei käytössä".
        assertFalse(fields.containsKey("_status_water_temp_total"))
        assertFalse(fields.containsKey("_status_air_temp_total"))
        assertFalse(fields.containsKey("_status_refrigerant_temp_total"))
        assertTrue(fields.containsKey("_status_pressure_total"))
    }

    @Test
    fun `vacuum pressure is not part of the pressure group`() {
        val fields = SensorStatus.buildStatusFields(
            channelRoles = mapOf("A#1" to ProbeRole.VacuumPressure),
            sensors = sensors,
            electricalConnected = false,
            electricalEnabled = true,
        )

        assertFalse(fields.containsKey("_status_pressure_total"))
    }

    @Test
    fun `electrical status is always sent`() {
        val fields = SensorStatus.buildStatusFields(
            channelRoles = emptyMap(),
            sensors = SensorSnapshot(),
            electricalConnected = true,
            electricalEnabled = true,
        )

        assertEquals(1.0, fields["_status_electrical_connected"]!!, 1e-9)
        assertEquals(1.0, fields["_status_electrical_enabled"]!!, 1e-9)

        val disabled = SensorStatus.buildStatusFields(
            channelRoles = emptyMap(),
            sensors = SensorSnapshot(),
            electricalConnected = false,
            electricalEnabled = false,
        )

        assertEquals(0.0, disabled["_status_electrical_connected"]!!, 1e-9)
        assertEquals(0.0, disabled["_status_electrical_enabled"]!!, 1e-9)
    }

    @Test
    fun `electrical meter is connected when the probe gives current`() {
        val roles = mapOf("A#1" to ProbeRole.ElectricalCurrent)
        val sensors = SensorSnapshot(electricalCurrentA = 12.3)

        assertTrue(SensorStatus.electricalConnected(roles, sensors))
    }

    @Test
    fun `electrical meter is connected when the probe gives voltage`() {
        val roles = mapOf("A#2" to ProbeRole.ElectricalVoltage)
        val sensors = SensorSnapshot(electricalVoltageV = 230.0)

        assertTrue(SensorStatus.electricalConnected(roles, sensors))
    }

    @Test
    fun `electrical meter is not connected without electrical roles`() {
        val roles = mapOf("A#1" to ProbeRole.SuctionTemperature)
        val sensors = SensorSnapshot(electricalCurrentA = 12.3)

        assertFalse(SensorStatus.electricalConnected(roles, sensors))
    }

    @Test
    fun `electrical meter is not connected when the probe gives no value`() {
        val roles = mapOf("A#1" to ProbeRole.ElectricalCurrent)

        assertFalse(SensorStatus.electricalConnected(roles, SensorSnapshot()))
    }

    @Test
    fun `indoor coil roles read their own measurement values`() {
        val sensors = SensorSnapshot(ilpIndoorCoilStartC = 36.5, ilpIndoorCoilEndC = 37.5)

        assertEquals(
            36.5,
            SensorStatus.valueOf(ProbeRole.IlpIndoorCoilStartTemperature, sensors)!!,
            1e-9,
        )
        assertEquals(
            37.5,
            SensorStatus.valueOf(ProbeRole.IlpIndoorCoilEndTemperature, sensors)!!,
            1e-9,
        )
    }
}
