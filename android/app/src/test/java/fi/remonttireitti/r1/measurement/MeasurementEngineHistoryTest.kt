package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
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
}
