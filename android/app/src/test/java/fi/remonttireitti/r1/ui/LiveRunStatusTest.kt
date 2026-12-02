package fi.remonttireitti.r1.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveRunStatusTest {

    @Test
    fun `heating with measured airflow shows power and cop`() {
        val status = liveRunStatus(
            heatingMode = true,
            defrosting = false,
            electricalKw = 0.94,
            ratedPowerW = 940.0,
            condCapacityKw = 3.2,
            condSideCop = 3.4,
        )
        assertEquals("Lämmitys päällä", status.modeText)
        assertEquals("Lämpöteho", status.powerLabel)
        assertEquals(3.2, status.powerKw!!, 1e-9)
        assertEquals(3.4, status.cop!!, 1e-9)
        assertEquals("0,94 kW", liveRunStatusValue(status.electricalKw))
    }

    @Test
    fun `missing airflow leaves heat power and cop blank`() {
        val status = liveRunStatus(
            heatingMode = true,
            defrosting = false,
            electricalKw = 0.19,
            ratedPowerW = 940.0,
            evapCapacityKw = null,
            condCapacityKw = null,
            circuitCop = 5.0,
            condSideCop = 5.0,
        )
        assertEquals("Pois", status.modeText)
        assertNull(status.powerKw)
        assertNull(status.cop)
        assertEquals("—", liveRunStatusValue(status.powerKw))
        assertEquals("—", liveRunStatusValue(status.cop, unit = ""))
    }
}
