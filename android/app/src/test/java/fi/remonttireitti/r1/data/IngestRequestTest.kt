package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SensorStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lähetyspaketin muodon testit.
 *
 * Sydänmentys lähetetään tyhjällä `readings`-listalla: palvelin päivittää vain
 * laitteen "viimeisin yhteys" eikä tallenna mittauksia. Jos tyhjä lista jäisi
 * pois rungosta, palvelin käsittelisi pyynnön mittauksena.
 */
class IngestRequestTest {

    @Test
    fun `heartbeat body contains empty readings`() {
        val body = supabaseJson.encodeToString(
            IngestRequest.serializer(),
            IngestRequest(
                hardwareId = "R1-30EDA0EAC3B0",
                firmwareVersion = "1.0.0",
                readings = emptyList(),
            ),
        )

        assertTrue(body.contains("\"readings\":[]"))
        assertTrue(body.contains("\"hardware_id\":\"R1-30EDA0EAC3B0\""))
    }

    @Test
    fun `status fields travel with the measurement payload`() {
        val sensors = SensorSnapshot(pLowBarG = 3.5, pHighBarG = 29.0)
        val statusFields = SensorStatus.buildStatusFields(
            channelRoles = mapOf(
                "A#1" to ProbeRole.LowPressure,
                "A#2" to ProbeRole.HighPressure,
            ),
            sensors = sensors,
            electricalConnected = false,
            electricalEnabled = true,
        )

        val payload = R1PayloadMapper.buildPayload(
            sensors = sensors,
            electricalPowerKw = null,
            supplyPhaseUsesThreeMeters = false,
            statusFields = statusFields,
        )

        assertEquals(2.0, payload["_status_pressure_connected"]!!, 1e-9)
        assertEquals(2.0, payload["_status_pressure_total"]!!, 1e-9)
        assertEquals(0.0, payload["_status_electrical_connected"]!!, 1e-9)
        assertEquals(1.0, payload["_status_electrical_enabled"]!!, 1e-9)
    }
}
