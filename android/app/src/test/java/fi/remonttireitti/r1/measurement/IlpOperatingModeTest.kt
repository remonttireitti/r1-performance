package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ILP:n toimintilan tunnistus.
 *
 * ILP:n 4-tieventtiili kääntää saman putken suunnan, joten tila ratkaistaan
 * kylmäaineen lämpötiloista: jäähdytyksessä T1 (paksu putki) on imukaasu ja
 * ulkoyksikön kenno T3 on lauhdutin, lämmityksessä päinvastoin. Käsin valittu
 * tila projektin asetuksista voittaa automaattisen tunnistuksen.
 */
class IlpOperatingModeTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `manual mode reads cooling heating and auto`() {
        assertNull(IlpOperatingMode.manualMode(null))
        assertNull(IlpOperatingMode.manualMode("auto"))
        assertEquals(false, IlpOperatingMode.manualMode("cooling"))
        assertEquals(true, IlpOperatingMode.manualMode("heating"))
    }

    @Test
    fun `refrigerant mode follows T1 against the outdoor coil`() {
        // Jäähdytys: T1 on imukaasu (viileä), T3 on lauhdutin (lämmin).
        assertEquals(false, IlpOperatingMode.refrigerantMode(5.0, 40.0))
        // Lämmitys: T1 on kuumakaasu, T3 on ulkoyksikön höyrystin (kylmä).
        assertEquals(true, IlpOperatingMode.refrigerantMode(60.0, -2.0))
    }

    @Test
    fun `refrigerant mode is unknown when the difference is too small`() {
        assertNull(IlpOperatingMode.refrigerantMode(null, 40.0))
        assertNull(IlpOperatingMode.refrigerantMode(5.0, null))
        // Ero alle 1 K ei erota tiloja.
        assertNull(IlpOperatingMode.refrigerantMode(20.0, 20.5))
    }

    @Test
    fun `indoor unit is the side that has both inlet and outlet`() {
        assertEquals(
            IlpOperatingMode.Side.Evaporator,
            IlpOperatingMode.indoorAirSide(20.0, 14.0, null, null),
        )
        // Höyrystimen puolella ei ole ilmaa lainkaan: sisäyksikkö on lauhdutin.
        assertEquals(
            IlpOperatingMode.Side.Condenser,
            IlpOperatingMode.indoorAirSide(null, null, 20.0, 38.0),
        )
        assertNull(IlpOperatingMode.indoorAirSide(null, null, null, null))
    }

    @Test
    fun `indoor air delta decides the mode`() {
        assertEquals(false, IlpOperatingMode.indoorAirMode(-10.0))
        assertEquals(true, IlpOperatingMode.indoorAirMode(18.0))
        assertNull(IlpOperatingMode.indoorAirMode(0.5))
        assertNull(IlpOperatingMode.indoorAirMode(null))
    }

    @Test
    fun `engine switches to heating from the refrigerant temperatures`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.updateSensors(SensorSnapshot(tSuctionC = 60.0, tLiquidC = -2.0))

        assertTrue(engine.state.value.heatingMode)
    }

    @Test
    fun `engine stays in cooling when the refrigerant temperatures say cooling`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.updateSensors(SensorSnapshot(tSuctionC = 5.0, tLiquidC = 40.0))

        assertFalse(engine.state.value.heatingMode)
    }

    @Test
    fun `manual mode wins over the refrigerant temperatures`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.setManualIlpMode(false)
        engine.updateSensors(SensorSnapshot(tSuctionC = 60.0, tLiquidC = -2.0))

        assertFalse(engine.state.value.heatingMode)
    }

    @Test
    fun `air temperature change needs two agreeing readings`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        // Lämmityksessä sisäilma lämpiää. Yksi poikkeava lukema ei vaihda tilaa.
        engine.updateSensors(SensorSnapshot(evapAirInC = 20.0, evapAirOutC = 38.0))
        assertFalse(engine.state.value.heatingMode)

        engine.updateSensors(SensorSnapshot(evapAirInC = 20.0, evapAirOutC = 38.0))
        assertTrue(engine.state.value.heatingMode)
    }

    @Test
    fun `cooling is detected from the indoor air temperature drop`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.updateSensors(SensorSnapshot(evapAirInC = 24.0, evapAirOutC = 14.0))
        engine.updateSensors(SensorSnapshot(evapAirInC = 24.0, evapAirOutC = 14.0))

        assertFalse(engine.state.value.heatingMode)
    }
}
