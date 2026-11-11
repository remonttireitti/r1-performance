package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Arvio- ja diagnoosilogiikan testit.
 *
 * Logiikka on sama kuin R1 Mittari PC -sovelluksessa: seulontasääntöjä, ei
 * valmistajan säätö- tai täyttöohjetta.
 */
class AssessmentsTest {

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

    /** Täydellinen, normaalin lämpötilan omaan mittaus. */
    private fun normalInput() = AssessmentInput(
        fluid = "R410A",
        expansion = "txv",
        electricalEnabled = true,
        compressorKnown = true,
        lowPressureBarG = 3.0,
        highPressureBarG = 12.0,
        suctionTempC = 8.0,
        dischargeTempC = 60.0,
        liquidTempC = 35.0,
        evapSaturationC = 0.0,
        condSaturationC = 45.0,
        superheatK = 6.0,
        subcoolingK = 5.0,
        cop = 3.2,
        electricalPowerW = 1800.0,
    )

    @Test
    fun `missing readings make the assessment partial`() {
        val result = AssessmentEngine.evaluate(
            AssessmentInput(lowPressureBarG = 3.0),
            properties,
        )

        assertTrue(result.any { it.level == AssessmentLevel.Limitation })
        val partial = result.first { it.title == "Arvio on osittainen" }
        assertTrue(partial.explanation.contains("korkeapaine"))
        assertTrue(partial.explanation.contains("imukaasu"))
    }

    @Test
    fun `normal values do not raise a warning`() {
        val result = AssessmentEngine.evaluate(normalInput(), properties)

        assertTrue(result.none { it.level == AssessmentLevel.Warning })
    }

    @Test
    fun `low pressure ratio raises a warning`() {
        val input = normalInput().copy(lowPressureBarG = 10.0, highPressureBarG = 11.0)
        val result = AssessmentEngine.evaluate(input, properties)

        val warning = result.firstOrNull { it.title.startsWith("Painesuhde") }
        assertTrue(warning != null)
        assertEquals(AssessmentLevel.Warning, warning!!.level)
    }

    @Test
    fun `superheat limits differ between txv and eev`() {
        val txv = AssessmentEngine.evaluate(normalInput().copy(superheatK = 10.0), properties)
        val eev = AssessmentEngine.evaluate(
            normalInput().copy(superheatK = 10.0, expansion = "eev"),
            properties,
        )

        val txvItem = txv.first { it.title.startsWith("Tulistus") }
        val eevItem = eev.first { it.title.startsWith("Tulistus") }
        // TXV:n yläraja on 12 K, EEV:n 8 K.
        assertEquals(AssessmentLevel.Reference, txvItem.level)
        assertEquals(AssessmentLevel.Warning, eevItem.level)
    }

    @Test
    fun `missing cop is a limitation`() {
        val input = normalInput().copy(cop = null, electricalPowerW = 100.0)
        val result = AssessmentEngine.evaluate(input, properties)

        val limitation = result.firstOrNull { it.title == "COP ei ole arvioitavissa" }
        assertTrue(limitation != null)
        assertEquals(AssessmentLevel.Limitation, limitation!!.level)
        assertTrue(limitation.explanation.contains("ei tarkoita nollahyötysuhdetta"))
    }

    @Test
    fun `manual values are mentioned as a note`() {
        val result = AssessmentEngine.evaluate(normalInput().copy(manualRoleCount = 2), properties)

        val note = result.firstOrNull { it.level == AssessmentLevel.Note }
        assertTrue(note != null)
        assertTrue(note!!.title.contains("2"))
    }

    @Test
    fun `at most six assessments are returned`() {
        val input = AssessmentInput(
            fluid = "R410A",
            manualRoleCount = 3,
            lowPressureBarG = null,
            highPressureBarG = null,
        )
        val result = AssessmentEngine.evaluate(input, properties)

        assertTrue(result.size <= 6)
    }
}
