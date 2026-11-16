package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Alimitoitettu höyrystin kylmiö- ja pakastinkoneikossa.
 *
 * Sama logiikka on verkkokäyttöliittymässä ja mittausasemassa.
 */
class EvaporatorSizingTest {

    /** Kylmäaineen taulukot testiresursseista. */
    private val properties: RefrigerantProperties by lazy {
        val stream = requireNotNull(
            javaClass.classLoader?.getResourceAsStream("refrigerant-tables.json"),
        ) { "refrigerant-tables.json puuttuu testiresursseista" }
        val tables = stream.bufferedReader().use { it.readText() }
            .let { Json { ignoreUnknownKeys = true }
                .decodeFromString(RefrigerantTables.serializer(), it) }
        RefrigerantProperties(tables)
    }

    @Test
    fun `normal approach temperature gives no finding`() {
        val sizing = EvaporatorSizing.evaluate(
            airOutC = 1.0,
            evapSatC = -10.0,
            superheatK = 8.0,
            subcoolingK = 5.0,
        )
        assertEquals(null, sizing)
    }

    @Test
    fun `missing superheat prevents the assessment`() {
        val sizing = EvaporatorSizing.evaluate(
            airOutC = 5.0,
            evapSatC = -10.0,
            superheatK = null,
            subcoolingK = 5.0,
        )
        assertEquals(null, sizing)
    }

    @Test
    fun `large approach with normal superheat means an undersized evaporator`() {
        val sizing = EvaporatorSizing.evaluate(
            airOutC = 5.0,
            evapSatC = -10.0,
            superheatK = 8.0,
            subcoolingK = 5.0,
        )!!
        assertEquals("undersized", sizing.state)
        assertTrue(sizing.title.contains("alimitoitettu"))
        assertTrue(sizing.explanation.contains("15,0 K"))
        assertTrue(sizing.reference.isNotBlank())
        assertTrue(sizing.action.isNotBlank())
    }

    @Test
    fun `large approach with low superheat means weak heat transfer`() {
        val sizing = EvaporatorSizing.evaluate(
            airOutC = 5.0,
            evapSatC = -10.0,
            superheatK = 2.0,
            subcoolingK = 5.0,
        )!!
        assertEquals("weak_transfer", sizing.state)
        assertTrue(sizing.title.contains("jäinen kenno"))
    }

    @Test
    fun `large approach with high superheat separates undercharge from a blockage`() {
        val low = EvaporatorSizing.evaluate(
            airOutC = 5.0,
            evapSatC = -10.0,
            superheatK = 20.0,
            subcoolingK = 1.0,
        )!!
        assertEquals("undercharge", low.state)
        assertTrue(low.title.contains("kylmäainevajaukseen"))
        val blocked = EvaporatorSizing.evaluate(
            airOutC = 5.0,
            evapSatC = -10.0,
            superheatK = 20.0,
            subcoolingK = 5.0,
        )!!
        assertEquals("blocked", blocked.state)
    }

    @Test
    fun `freezer superheat is normal and not undercharge`() {
        val freezer = EvaporatorSizing.evaluate(
            airOutC = -10.0,
            evapSatC = -25.0,
            superheatK = 25.0,
            subcoolingK = 5.0,
            isFreezer = true,
        )!!
        assertEquals("undersized", freezer.state)
        val freezerHigh = EvaporatorSizing.evaluate(
            airOutC = -10.0,
            evapSatC = -25.0,
            superheatK = 35.0,
            subcoolingK = 5.0,
            isFreezer = true,
        )!!
        assertEquals("blocked", freezerHigh.state)
        assertTrue(freezerHigh.explanation.contains("20–30 K"))
    }

    @Test
    fun `cold room assessment reports the undersized evaporator`() {
        val input = AssessmentInput(
            fluid = "R410A",
            expansion = "txv",
            electricalEnabled = true,
            compressorKnown = true,
            lowPressureBarG = 3.0,
            highPressureBarG = 12.0,
            suctionTempC = 8.0,
            dischargeTempC = 60.0,
            liquidTempC = 35.0,
            evapSaturationC = -10.0,
            condSaturationC = 45.0,
            evapOutC = 5.0,
            superheatK = 8.0,
            subcoolingK = 5.0,
            cop = 3.2,
            electricalPowerW = 1800.0,
            evapSideType = "direct",
            equipmentType = "cold_room",
        )
        val result = AssessmentEngine.evaluate(input, properties)

        val warning = result.firstOrNull { it.title.contains("alimitoitettu") }
        assertTrue(warning != null)
        assertEquals(AssessmentLevel.Warning, warning!!.level)
        assertTrue(warning.explanation.contains("15,0 K"))
        assertTrue(warning.reference != null)
        assertTrue(warning.action != null)
    }

    @Test
    fun `split unit gets no sizing warning`() {
        val input = AssessmentInput(
            fluid = "R410A",
            lowPressureBarG = 3.0,
            highPressureBarG = 12.0,
            suctionTempC = 8.0,
            dischargeTempC = 60.0,
            liquidTempC = 35.0,
            evapSaturationC = -10.0,
            condSaturationC = 45.0,
            evapOutC = 5.0,
            superheatK = 8.0,
            subcoolingK = 5.0,
            evapSideType = "air",
            equipmentType = "air_to_air_hp",
        )
        val result = AssessmentEngine.evaluate(input, properties)

        assertTrue(result.none { it.title.contains("alimitoitettu") })
    }
}
