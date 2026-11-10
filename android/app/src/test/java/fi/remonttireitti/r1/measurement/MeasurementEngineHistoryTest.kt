package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mittausmoottorin historian testit.
 *
 * Kaavion historia täyttyy vain mittauksen ollessa käynnissä, eikä turhia
 * pisteitä lisätä.
 */
class MeasurementEngineHistoryTest {

    /** Kellon aika, jota testi ohjaa. */
    private var now: Long = 1_000_000L

    private fun engine(): MeasurementEngine =
        MeasurementEngine(
            CopCalculator(RefrigerantProperties(RefrigerantTables())),
            clock = { now },
        )

    /** Ilmapuolen anturilukema, joka muuttuu joka kierroksella. */
    private fun snapshot(step: Int): SensorSnapshot = SensorSnapshot(
        evapAirInC = 20.0 + step * 0.1,
        evapAirOutC = 8.0 + step * 0.1,
        evapAirFlowM3h = 1000.0,
    )

    /**
     * Moottori, jossa kylmäaineen taulukot ovat käytössä.
     *
     * Tarvitaan paine- ja lämpötilalukemien yhteydessä, jolloin lasketaan
     * myös kylmäpiirin COP.
     */
    private fun engineWithTables(): MeasurementEngine {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("refrigerant-tables.json"),
        ) { "refrigerant-tables.json puuttuu testiresursseista" }
        val tables = stream.bufferedReader().use { it.readText() }
            .let { kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .decodeFromString(RefrigerantTables.serializer(), it) }
        return MeasurementEngine(
            CopCalculator(RefrigerantProperties(tables)),
            clock = { now },
        )
    }

    @Test
    fun `history fills while the measurement is running`() {
        val engine = engine()
        engine.setRunning(true)

        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateSensors(snapshot(1))
        now += 2_000L
        engine.updateSensors(snapshot(2))

        val points = engine.history.points()
        assertEquals(3, points.size)
        assertEquals(1_000_000L, points.first().tMillis)
        assertEquals(1_004_000L, points.last().tMillis)
    }

    @Test
    fun `history stays empty when the measurement is not running`() {
        val engine = engine()

        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateSensors(snapshot(1))

        assertTrue(engine.history.points().isEmpty())
    }

    @Test
    fun `history does not grow over the maximum`() {
        val engine = engine()
        engine.setRunning(true)

        repeat(300) { step ->
            now += 2_000L
            engine.updateSensors(snapshot(step))
        }

        assertEquals(240, engine.history.size)
    }

    @Test
    fun `unchanged values do not add new points`() {
        val engine = engine()
        engine.setRunning(true)

        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateSensors(snapshot(0))

        assertEquals(1, engine.history.size)
    }

    @Test
    fun `history stays visible after the measurement is stopped`() {
        val engine = engine()
        engine.setRunning(true)
        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateSensors(snapshot(1))

        engine.setRunning(false)

        assertEquals(2, engine.history.size)
    }

    @Test
    fun `history point contains the measured values`() {
        val engine = engine()
        engine.setRunning(true)

        engine.updateSensors(snapshot(0))

        val point = engine.history.latest!!
        assertEquals(20.0, point.evapAirInC!!, 0.0001)
        assertEquals(8.0, point.evapAirOutC!!, 0.0001)
        assertTrue((point.coolingKw ?: 0.0) > 0.0)
    }

    @Test
    fun `history point contains the sensor values shown in the chart`() {
        val engine = engineWithTables()
        engine.setRunning(true)

        engine.updateSensors(
            SensorSnapshot(
                pLowBarG = 2.4,
                pHighBarG = 11.8,
                tSuctionC = 4.2,
                tDischargeC = 48.5,
                tLiquidC = 31.2,
                tCoilC = 36.4,
                evapInC = 11.5,
                evapOutC = 7.5,
                evapAirInC = 20.0,
                evapAirOutC = 8.0,
                condInC = 27.5,
                condOutC = 32.5,
                condAirInC = 30.0,
                condAirOutC = 40.0,
            ),
        )

        val point = engine.history.latest!!
        assertEquals(2.4, point.pLowBarG!!, 0.0001)
        assertEquals(11.8, point.pHighBarG!!, 0.0001)
        assertEquals(4.2, point.tSuctionC!!, 0.0001)
        assertEquals(48.5, point.tDischargeC!!, 0.0001)
        assertEquals(31.2, point.tLiquidC!!, 0.0001)
        assertEquals(36.4, point.tCoilC!!, 0.0001)
        assertEquals(11.5, point.evapInC!!, 0.0001)
        assertEquals(7.5, point.evapOutC!!, 0.0001)
        assertEquals(27.5, point.condInC!!, 0.0001)
        assertEquals(32.5, point.condOutC!!, 0.0001)
        assertEquals(30.0, point.condAirInC!!, 0.0001)
        assertEquals(40.0, point.condAirOutC!!, 0.0001)
    }

    @Test
    fun `history point stores electrical power in watts`() {
        val engine = engine()
        engine.setRunning(true)

        engine.updateSensors(snapshot(0))
        now += 2_000L
        engine.updateElectrical(
            fi.remonttireitti.r1.measurement.ThreePhaseElectrical(
                powerKw = 2.5,
                voltageL1 = 230.0,
                voltageL2 = 230.0,
                voltageL3 = 230.0,
                currentL1 = 4.0,
                currentL2 = 4.0,
                currentL3 = 4.0,
                powerFactorL1 = 1.0,
                powerFactorL2 = 1.0,
                powerFactorL3 = 1.0,
                totalPowerKw = 2.5,
                energyWh = 0.0,
            ),
        )

        val point = engine.history.latest!!
        assertNotNull(point.electricalW)
        assertEquals(point.electricalKw!! * 1000.0, point.electricalW!!, 0.0001)
    }
}
