package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ilma- ja vesipuolen lämpötehon laskennan testit.
 *
 * Lauhdutinpuolen ilman lämpöteho on tärkeä lämmönluovutusasteen tarkistukseen,
 * ja kosteusantureiden kanssa teho lasketaan märän ilman entalpiasta.
 */
class MeasurementEngineCapacityTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `condenser air side capacity is calculated from flow and temperatures`() {
        val engine = engine()

        engine.updateSensors(
            SensorSnapshot(
                condAirInC = 30.0,
                condAirOutC = 40.0,
                condAirFlowM3h = 1000.0,
            ),
        )

        val state = engine.state.value
        assertNotNull(state.condCapacityKw)
        // Kuivan ilman laskenta: 1000 m³/h, 10 K -> -3,35 kW (ilma lämpiää).
        assertEquals(-3.35, state.condCapacityKw!!, 0.05)
        assertEquals(MeasurementEngine.METHOD_DRY_AIR, state.condCapacityMethod)
    }

    @Test
    fun `condenser capacity uses moist air when humidity is known`() {
        val engine = engine()

        engine.updateSensors(
            SensorSnapshot(
                condAirInC = 30.0,
                condAirOutC = 40.0,
                condAirFlowM3h = 1000.0,
                condAirInHumidityPct = 50.0,
                condAirOutHumidityPct = 55.0,
            ),
        )

        val state = engine.state.value
        assertNotNull(state.condCapacityKw)
        assertEquals(MeasurementEngine.METHOD_MOIST_AIR, state.condCapacityMethod)
    }

    @Test
    fun `evaporator capacity uses moist air when humidity is known`() {
        val engine = engine()

        engine.updateSensors(
            SensorSnapshot(
                evapAirInC = 20.0,
                evapAirOutC = 8.0,
                evapAirFlowM3h = 1000.0,
                evapAirInHumidityPct = 50.0,
                evapAirOutHumidityPct = 50.0,
            ),
        )

        val state = engine.state.value
        assertNotNull(state.evapCapacityKw)
        assertTrue(state.evapCapacityKw!! > 0.0)
        assertEquals(MeasurementEngine.METHOD_MOIST_AIR, state.evapCapacityMethod)
    }

    @Test
    fun `water side capacity keeps the water method`() {
        val engine = engine()

        engine.updateSensors(
            SensorSnapshot(
                evapInC = 35.0,
                evapOutC = 30.0,
                evapWaterFlowLpm = 10.0,
            ),
        )

        val state = engine.state.value
        assertNotNull(state.evapCapacityKw)
        assertEquals(3.48, state.evapCapacityKw!!, 0.05)
        assertEquals(MeasurementEngine.METHOD_WATER, state.evapCapacityMethod)
    }

    @Test
    fun `capacity is null without flow or temperatures`() {
        val engine = engine()

        engine.updateSensors(SensorSnapshot())

        val state = engine.state.value
        assertNull(state.evapCapacityKw)
        assertNull(state.condCapacityKw)
        assertNull(state.evapCapacityMethod)
    }
}
