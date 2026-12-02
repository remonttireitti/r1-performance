package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IlpSuctionEstimateTest {

    private val properties: RefrigerantProperties by lazy {
        val stream = javaClass.classLoader?.getResourceAsStream("refrigerant-tables.json")
        val raw = requireNotNull(stream) { "refrigerant-tables.json puuttuu testiresursseista" }
        raw.bufferedReader().use { it.readText() }
            .let {
                kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                    .decodeFromString(RefrigerantTables.serializer(), it)
            }
            .let { RefrigerantProperties(it) }
    }

    @Test
    fun `measured second pressure wins over the estimate`() {
        val estimate = IlpSuctionEstimate.estimatedSuctionBarG(
            heating = true,
            defrosting = false,
            powerKw = 0.9,
            ratedPowerW = 940.0,
            measuredSecondBarG = 8.5,
            coilC = 8.2,
            refrigerant = "R410A",
            properties = properties,
        )
        assertNull(estimate)
    }

    @Test
    fun `atmospheric noise on unused P2 does not count as measured`() {
        assertFalse(IlpSuctionEstimate.circuitPressureUsable(0.01))
        assertFalse(IlpSuctionEstimate.circuitPressureUsable(null))
        assertTrue(IlpSuctionEstimate.circuitPressureUsable(8.5))
    }

    @Test
    fun `heating estimate follows T3 minus 5 K for R410A`() {
        val estimate = IlpSuctionEstimate.estimatedSuctionBarG(
            heating = true,
            defrosting = false,
            powerKw = 0.9,
            ratedPowerW = 940.0,
            measuredSecondBarG = null,
            coilC = 8.2,
            refrigerant = "R410A",
            properties = properties,
        )
        assertNotNull(estimate)
        // T3 8,2 °C → 3,2 °C kylläispaine, noin 7,8 bar(g)
        assertEquals(7.82, estimate!!, 0.3)
    }

    @Test
    fun `no estimate when the compressor is idle or in defrost`() {
        val args = { power: Double?, defrost: Boolean, heating: Boolean ->
            IlpSuctionEstimate.estimatedSuctionBarG(
                heating = heating,
                defrosting = defrost,
                powerKw = power,
                ratedPowerW = 940.0,
                measuredSecondBarG = null,
                coilC = 8.2,
                refrigerant = "R410A",
                properties = properties,
            )
        }
        assertNull(args(0.19, false, true)) // 190 W <= 188 W
        assertNull(args(0.9, true, true))
        assertNull(args(0.9, false, false))
        assertNotNull(args(0.9, false, true))
    }

    @Test
    fun `idle threshold is 20 percent of rated power or 50 W`() {
        assertTrue(IlpSuctionEstimate.electricallyIdle(0.19, 940.0))
        assertFalse(IlpSuctionEstimate.electricallyIdle(0.9, 940.0))
        assertTrue(IlpSuctionEstimate.electricallyIdle(0.04, null))
        assertFalse(IlpSuctionEstimate.electricallyIdle(0.19, null))
    }

    @Test
    fun `recent peak electrical power supplies the run threshold`() {
        val now = 1_000_000L
        val history = listOf(
            HistoryPoint(tMillis = now - 10 * 60_000, electricalKw = 0.94),
            HistoryPoint(tMillis = now, electricalKw = 0.19),
        )
        assertEquals(940.0, IlpSuctionEstimate.recentPeakElectricalW(history, now)!!, 1e-9)
        assertTrue(IlpSuctionEstimate.electricallyIdle(0.19, IlpSuctionEstimate.recentPeakElectricalW(history, now)))
    }
}
