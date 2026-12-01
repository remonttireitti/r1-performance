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

    @Test
    fun `indoor outlet air is the side that has both temperatures`() {
        assertEquals(14.0, IlpOperatingMode.indoorOutletAirC(20.0, 14.0, null, null)!!, 0.0001)
        assertEquals(38.0, IlpOperatingMode.indoorOutletAirC(null, null, 20.0, 38.0)!!, 0.0001)
        assertNull(IlpOperatingMode.indoorOutletAirC(null, null, null, null))
    }

    @Test
    fun `indoor coil temperature is derived from the outlet air`() {
        // Jäähdytyksessä kenno on puhallusilmaa kylmämpi.
        assertEquals(12.5, IlpOperatingMode.indoorCoilTemperature(false, 14.0)!!, 0.0001)
        // Lämmityksessä kenno on puhallusilmaa lämpimämpi.
        assertEquals(39.5, IlpOperatingMode.indoorCoilTemperature(true, 38.0)!!, 0.0001)
        // Epäselvässä tilassa arvoa ei näytetä.
        assertNull(IlpOperatingMode.indoorCoilTemperature(null, 14.0))
        // Ilman puhallusilman lukemaa arvoa ei ole.
        assertNull(IlpOperatingMode.indoorCoilTemperature(false, null))
    }

    @Test
    fun `defrost is detected from the collapsed supply air temperature`() {
        // Lämmityksen puhallusilma lämpeni ennen vähintään 3 K ja nyt ei
        // lämene lainkaan: ulkoyksikön kenno jäätää.
        assertTrue(IlpOperatingMode.defrostDetected(true, 0.0, 4.0))
        assertTrue(IlpOperatingMode.defrostDetected(true, -1.0, 3.0))
        // Puhallusilma lämpeni edelleen: ei sulatusta.
        assertFalse(IlpOperatingMode.defrostDetected(true, 2.0, 4.0))
        // Lämpeneminen jäi alle kolmen kelvin: ei sulatusta.
        assertFalse(IlpOperatingMode.defrostDetected(true, 0.0, 2.5))
        // Jäähdytyksessä ei sulatusta ole.
        assertFalse(IlpOperatingMode.defrostDetected(false, 0.0, 4.0))
        assertFalse(IlpOperatingMode.defrostDetected(true, null, 4.0))
        assertFalse(IlpOperatingMode.defrostDetected(true, 0.0, null))
    }

    @Test
    fun `engine marks defrost when the supply air stops warming`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.setManualIlpMode(true)
        // Lämmityksessä puhallusilma lämpeni 4 K.
        engine.updateSensors(SensorSnapshot(condAirInC = 20.0, condAirOutC = 24.0))
        assertFalse(engine.state.value.defrosting)

        // Nyt puhallusilma ei lämene lainkaan: kenno jäätää.
        engine.updateSensors(SensorSnapshot(condAirInC = 20.0, condAirOutC = 20.0))
        assertTrue(engine.state.value.defrosting)
    }

    @Test
    fun `mode is confirmed when the readings decide the mode`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        // Lukemattomassa laitteessa tila on epäselvä.
        assertFalse(engine.state.value.ilpModeConfirmed)

        // Epäselvä ilman lämpötilaero ei varmista tilaa.
        engine.updateSensors(SensorSnapshot(evapAirInC = 20.0, evapAirOutC = 20.5))
        assertFalse(engine.state.value.ilpModeConfirmed)

        // Ratkaiseva ilman lämpötilaero varmistaa tilan.
        engine.updateSensors(SensorSnapshot(evapAirInC = 24.0, evapAirOutC = 14.0))
        assertTrue(engine.state.value.ilpModeConfirmed)
    }

    @Test
    fun `manual mode is confirmed right away`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.setManualIlpMode(true)

        assertTrue(engine.state.value.ilpModeConfirmed)
        assertTrue(engine.state.value.heatingMode)
    }

    @Test
    fun `pipe readings stay physical while the refrigerant roles swap`() {
        val engine = engine()
        engine.setAutomaticIlpMode(true)
        engine.setManualIlpMode(true)
        // T1 on paksu putki, T2 ohut putki, T3 ulkoyksikön kenno ja T4
        // ulkoyksikön puhallus.
        engine.updateSensors(
            SensorSnapshot(
                tSuctionC = 55.0,
                tExpansionOutC = 8.0,
                tLiquidC = 20.0,
                tDischargeC = 22.0,
            )
        )

        // Laitteen omat lukemat pysyvät fyysisinä, joten putkille näytetään
        // aina raaka arvo.
        val raw = engine.state.value.sensors
        assertEquals(55.0, raw.tSuctionC!!, 0.0001)
        assertEquals(8.0, raw.tExpansionOutC!!, 0.0001)
        assertEquals(20.0, raw.tLiquidC!!, 0.0001)
        assertEquals(22.0, raw.tDischargeC!!, 0.0001)

        // Laskennan näkymä kääntää kylmäaineen roolit: lämmityksessä T1 on
        // kuumakaasu ja T2 nestelinja.
        val effective = engine.effectiveSensors()
        assertNull(effective.tSuctionC)
        assertEquals(55.0, effective.tDischargeC!!, 0.0001)
        assertEquals(8.0, effective.tLiquidC!!, 0.0001)
    }
}
