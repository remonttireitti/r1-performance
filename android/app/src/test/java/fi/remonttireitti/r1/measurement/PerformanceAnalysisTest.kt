package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mittauksen luotettavuuden analyysien testit.
 *
 * Logiikka on sama kuin R1 Mittari PC -sovelluksessa: lähestymislämpötila,
 * energiatasapainon ristiintarkistus ja kylmäaineen vajaus / ylitäyttö.
 */
class PerformanceAnalysisTest {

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

    /** COP-laskennan tulos, jossa kylmäteho on 5,0 kW. */
    private fun copResult(
        coolingCapacityKw: Double? = 5.0,
        massFlowKgS: Double? = 0.05,
        suctionEnthalpyKjKg: Double? = 270.0,
        evaporationTempC: Double? = 0.0,
        condensingTempC: Double? = 45.0,
        superheatK: Double? = 6.0,
        subcoolingK: Double? = 5.0,
    ) = CopCalculator.Result(
        coolingCapacityKw = coolingCapacityKw,
        electricalPowerKw = 1.5,
        cop = 3.3,
        massFlowKgS = massFlowKgS,
        suctionEnthalpyKjKg = suctionEnthalpyKjKg,
        evaporatorOutletEnthalpyKjKg = 250.0,
        evaporationTempC = evaporationTempC,
        condensingTempC = condensingTempC,
        superheatK = superheatK,
        subcoolingK = subcoolingK,
    )

    /** Analyysi jäähdytystilassa. */
    private fun coolingAnalysis(
        sensors: SensorSnapshot = SensorSnapshot(),
        cop: CopCalculator.Result? = copResult(),
        evapCapacityKw: Double? = 5.0,
        condCapacityKw: Double? = -6.0,
    ) = PerformanceAnalysis.evaluate(
        sensors = sensors,
        cop = cop,
        evapCapacityKw = evapCapacityKw,
        condCapacityKw = condCapacityKw,
        heatingMode = false,
        refrigerant = "R410A",
        properties = properties,
    )

    @Test
    fun `matching sides give no energy balance warning`() {
        val analysis = coolingAnalysis(evapCapacityKw = 5.0)

        assertNotNull(analysis.balance.deviationPct)
        assertEquals(0.0, analysis.balance.deviationPct!!, 0.0001)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        assertTrue(assessments.none { it.title.startsWith("Energiatasapaino") })
    }

    @Test
    fun `deviating sides raise an energy balance warning`() {
        // Kylmäainepuoli 5,0 kW ja liuospuoli 4,0 kW -> poikkeama 20 %.
        val analysis = coolingAnalysis(evapCapacityKw = 4.0)

        assertEquals(20.0, analysis.balance.deviationPct!!, 0.01)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        val warning = assessments.first { it.title == "Energiatasapaino ei täsmää" }
        assertEquals(AssessmentLevel.Warning, warning.level)
        assertEquals(
            "Energiatasapaino ei täsmää: kylmäainepuolen ja liuospuolen lämpötehot " +
                "eroavat 20,0 % (kylmäaine 5,00 kW, liuos 4,00 kW). Tarkista käsin " +
                "syötetty virtaama, liuosen tiheys ja lämmökapasiteetti sekä antureiden sijoitus.",
            warning.explanation,
        )
    }

    @Test
    fun `small deviation is only a note`() {
        // Kylmäainepuoli 5,0 kW ja liuospuoli 4,7 kW -> poikkeama 6 %.
        val analysis = coolingAnalysis(evapCapacityKw = 4.7)

        assertEquals(6.0, analysis.balance.deviationPct!!, 0.01)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        val note = assessments.first { it.title == "Energiatasapainon poikkeama" }
        assertEquals(AssessmentLevel.Note, note.level)
        assertEquals(
            "Energiatasapainon poikkeama on 6,0 % (kylmäaine 5,00 kW, liuos 4,70 kW). " +
                "Pieni virtaama- tai anturivirhe selittää osan siitä.",
            note.explanation,
        )
    }

    @Test
    fun `small approach temperature raises a warning`() {
        // Vesi lähtee 2,0 K päälle kylläislämpötilan: mitattua lämpötilaa ei voi luottaa.
        val analysis = coolingAnalysis(
            sensors = SensorSnapshot(evapOutC = 2.0, condOutC = 50.0),
        )

        assertEquals(2.0, analysis.approach.evaporatorK!!, 0.0001)
        assertEquals(5.0, analysis.approach.condenserK!!, 0.0001)
        assertTrue(analysis.approach.evaporatorTooSmall)
        assertTrue(!analysis.approach.condenserTooSmall)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(
                analysis = analysis,
                evapOutC = 2.0,
                evapSaturationC = 0.0,
                evapMedium = "Vesi",
            ),
            properties,
        )
        val warning = assessments.first { it.title == "Höyrystimen lähestymislämpö on pieni" }
        assertEquals(AssessmentLevel.Warning, warning.level)
        assertEquals(
            "Höyrystimen lähestymislämpö on pieni (2,0 K): mitattu lähtölämpötila 2,0 °C " +
                "(vesi) ja kylmäaineen höyrystymislämpö 0,0 °C. Lähestymislämpö kertoo, " +
                "kuinka lähellä lämmönvaihtimen toinen puoli pääsee kylmäaineen " +
                "kylläispisteeseen. Pieni arvo tarkoittaa, ettei mitattua lämpötilaa voi " +
                "erottaa kylläislämpötilasta: yhden asteen mittausvirhe on noin 50 % itse " +
                "lämpötilaeroon nähden, joten höyrystimen lämpötehoa ei voi pitää " +
                "luotettavana. Varmista antureiden eristäminen, asennus lämpötahnalla ja " +
                "eristyksellä putken pinnalle sekä painemittauksen tarkkuus. " +
                "Viitearvot: lähestymislämpö vähintään 3 K, eli höyrystimen lähtölämpötila " +
                "vähintään 3,0 °C (mitattu 2,0 °C). " +
                "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla, " +
                "anturien mittauspaikka sekä painemittauksen tarkkuus. Jos lukemat ovat kunnossa, " +
                "tarkista kylmäaineen määrä: vajaus kasvattaa tulistusta ja pienentää lähestymistä.",
            warning.explanation,
        )
    }

    @Test
    fun `sub kelvin approach temperature is reported as a multiple`() {
        val analysis = coolingAnalysis(
            sensors = SensorSnapshot(evapOutC = 5.0, condOutC = 50.0),
            cop = copResult(evaporationTempC = 5.16),
        )

        assertEquals(-0.16, analysis.approach.evaporatorK!!, 0.0001)
        assertTrue(analysis.approach.evaporatorTooSmall)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(
                analysis = analysis,
                evapOutC = 5.0,
                evapSaturationC = 5.16,
                evapMedium = "Vesi",
            ),
            properties,
        )
        val warning = assessments.first { it.title == "Höyrystimen lähestymislämpö on pieni" }
        assertEquals(
            "Höyrystimen lähestymislämpö on pieni (0,16 K): mitattu lähtölämpötila 5,0 °C " +
                "(vesi) ja kylmäaineen höyrystymislämpö 5,2 °C. Lähestymislämpö kertoo, " +
                "kuinka lähellä lämmönvaihtimen toinen puoli pääsee kylmäaineen " +
                "kylläispisteeseen. Pieni arvo tarkoittaa, ettei mitattua lämpötilaa voi " +
                "erottaa kylläislämpötilasta: yhden asteen mittausvirhe on noin " +
                "6-kertainen itse lämpötilaeroon nähden, joten höyrystimen lämpötehoa ei " +
                "voi pitää luotettavana. Varmista antureiden eristäminen, asennus " +
                "lämpötahnalla ja eristyksellä putken pinnalle sekä painemittauksen tarkkuus. " +
                "Viitearvot: lähestymislämpö vähintään 3 K, eli höyrystimen lähtölämpötila " +
                "vähintään 8,2 °C (mitattu 5,0 °C). " +
                "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla, " +
                "anturien mittauspaikka sekä painemittauksen tarkkuus. Jos lukemat ovat kunnossa, " +
                "tarkista kylmäaineen määrä: vajaus kasvattaa tulistusta ja pienentää lähestymistä.",
            warning.explanation,
        )
    }

    @Test
    fun `small fluid side delta makes the heat output sensitive`() {
        // Liuros lähtee 0,16 K lämpimämmäksi kuin tuli: lämpöteho on hyvin herkkä.
        val analysis = coolingAnalysis(
            sensors = SensorSnapshot(evapInC = 12.0, evapOutC = 11.84, condOutC = 50.0),
        )

        assertEquals(0.16, analysis.fluidDelta.evaporatorK!!, 0.0001)
        assertTrue(analysis.fluidDelta.evaporatorTooSmall)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis, evapMedium = "Keruuliuos"),
            properties,
        )
        val warning = assessments.first { it.title == "Höyrystimen lämpötilaero on pieni" }
        assertEquals(AssessmentLevel.Warning, warning.level)
        assertEquals(
            "Höyrystimen lämpötilaero on pieni (0,16 K, keruuliuos): lämpöteho lasketaan " +
                "tästä lämpötilaerosta (Q = m_dot · cp · ΔT), joten yhden asteen mittausvirhe " +
                "muuttaa lämpötehoa noin 625 %:lla. Varmista antureiden eristäminen ja " +
                "asennus lämpötahnalla ja eristyksellä putken pinnalle. " +
                "Viitearvot: lämpötilaero vähintään 3 K (mitattu 0,2 K). " +
                "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla " +
                "sekä anturien mittauspaikka (eri putkiosilla, ei samassa). Jos lukemat ovat " +
                "kunnossa, tarkista liuospuolen virtaama: liian suuri virtaama piekentää " +
                "lämpötilaeroa.",
            warning.explanation,
        )
    }

    @Test
    fun `approach temperature uses the air side when water is not measured`() {
        val analysis = coolingAnalysis(
            sensors = SensorSnapshot(evapAirOutC = 8.0, condAirOutC = 50.0),
        )

        assertEquals(8.0, analysis.approach.evaporatorK!!, 0.0001)
        assertEquals(5.0, analysis.approach.condenserK!!, 0.0001)
    }

    @Test
    fun `too little refrigerant is detected`() {
        val analysis = coolingAnalysis(cop = copResult(superheatK = 15.0, subcoolingK = 1.0))

        assertTrue(analysis.charge.undercharged)
        assertTrue(!analysis.charge.overcharged)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        val warning = assessments.first { it.title == "Kylmäainetta on liian vähän" }
        assertEquals(AssessmentLevel.Warning, warning.level)
        assertEquals(
            "Suuri tulistus ja pieni alijäähdytys: kylmäainetta on liian vähän. " +
                "Tarkista kylmäainemäärä ja vuoto.",
            warning.explanation,
        )
    }

    @Test
    fun `too much refrigerant is detected`() {
        val analysis = coolingAnalysis(cop = copResult(superheatK = 2.0, subcoolingK = 10.0))

        assertTrue(analysis.charge.overcharged)
        assertTrue(!analysis.charge.undercharged)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        val warning = assessments.first { it.title == "Kylmäainetta on liikaa" }
        assertEquals(AssessmentLevel.Warning, warning.level)
        assertEquals(
            "Suuri alijäähdytys ja pieni tulistus: kylmäainetta on liikaa. " +
                "Tarkista kylmäainemäärä.",
            warning.explanation,
        )
    }

    @Test
    fun `heating mode compares the condenser side`() {
        val massFlow = 0.05
        val h1 = 270.0
        val pCondAbs = 12.0 + PerformanceAnalysis.ATMOSPHERE_BAR
        val h2 = properties.superheatedEnthalpy("R410A", pCondAbs, 60.0 - 45.0)
        val expected = properties.refrigerationCapacity(massFlow, h2, h1)

        val analysis = PerformanceAnalysis.evaluate(
            sensors = SensorSnapshot(pHighBarG = 12.0, tDischargeC = 60.0),
            cop = copResult(
                coolingCapacityKw = null,
                massFlowKgS = massFlow,
                suctionEnthalpyKjKg = h1,
            ),
            evapCapacityKw = null,
            condCapacityKw = -expected,
            heatingMode = true,
            refrigerant = "R410A",
            properties = properties,
        )

        assertTrue(analysis.balance.heatingMode)
        assertNotNull(analysis.balance.deviationPct)
        assertEquals(0.0, analysis.balance.deviationPct!!, 0.01)
    }

    @Test
    fun `heating mode without enthalpy is skipped and explained`() {
        val analysis = PerformanceAnalysis.evaluate(
            sensors = SensorSnapshot(),
            cop = copResult(coolingCapacityKw = null),
            evapCapacityKw = null,
            condCapacityKw = -6.0,
            heatingMode = true,
            refrigerant = "R410A",
            properties = properties,
        )

        assertNull(analysis.balance.deviationPct)
        assertNotNull(analysis.balance.skippedReason)

        val assessments = AssessmentEngine.evaluate(
            AssessmentInput(analysis = analysis),
            properties,
        )
        val limitation = assessments.first {
            it.title == "Energiatasapainon tarkistus ei ole käytettävissä"
        }
        assertEquals(AssessmentLevel.Limitation, limitation.level)
        assertTrue(limitation.explanation.contains("Lämmitystilassa"))
    }
}
