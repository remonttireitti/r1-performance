package fi.remonttireitti.r1.cop

import fi.remonttireitti.r1.compressor.Compressor
import fi.remonttireitti.r1.compressor.En12900
import fi.remonttireitti.r1.compressor.volumetricEfficiencyFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * COP-laskennan testit.
 *
 * Taulukot ladataan testin alle (CoolPropista generoitu).
 */
class CopCalculatorTest {

    private val tables: RefrigerantTables by lazy {
        val stream = javaClass.classLoader?.getResourceAsStream("refrigerant-tables.json")
        val raw = requireNotNull(stream) { "refrigerant-tables.json puuttuu testiresursseista" }
        raw.bufferedReader().use { it.readText() }
            .let { kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .decodeFromString(RefrigerantTables.serializer(), it) }
    }

    private val properties = RefrigerantProperties(tables)
    private val calculator = CopCalculator(properties)

    @Test
    fun `saturation temperatures are ordered correctly`() {
        val bubble = properties.saturationTemperature("R410A", 10.0, bubble = true)
        val dew = properties.saturationTemperature("R410A", 10.0, bubble = false)
        assertTrue("kuplalämpötila $bubble ei saa olla alle kastepisteen $dew", bubble <= dew)
    }

    @Test
    fun `superheated enthalpy is above saturated vapor enthalpy`() {
        val satVapor = properties.saturatedVaporEnthalpy("R410A", 10.0)
        val superheated = properties.superheatedEnthalpy("R410A", 10.0, 20.0)
        assertTrue(
            "ylikuuma entalpia $superheated ei saa olla alle kylläisen höyryn $satVapor",
            superheated > satVapor,
        )
    }

    @Test
    fun `refrigeration capacity uses h1 minus h4`() {
        // Tarkistus: kylmäteho on m_dot * (h1 - h4), ei h2 - h1.
        val h1 = properties.superheatedEnthalpy("R410A", 3.0, 6.0)
        val h4 = properties.saturatedLiquidEnthalpy("R410A", 3.0)
        val massFlow = 0.05
        val capacity = properties.refrigerationCapacity(massFlow, h1, h4)
        assertEquals(massFlow * (h1 - h4), capacity, 1e-9)
        assertTrue("kylmätehon pitää olla positiivinen", capacity > 0)
    }

    @Test
    fun `generic compressor mode produces mass flow and cop`() {
        val setup = CopCalculator.CompressorSetup(
            genericDisplacementM3h = 11.7,
            genericVolumetricEfficiency = 0.72,
        )
        val result = calculator.calculate(
            fluid = "R410A",
            pLowBarG = 3.5,
            pHighBarG = 29.0,
            tSuctionC = 5.0,
            tDischargeC = 45.0,
            tLiquidC = 38.0,
            setup = setup,
            electricalPowerKw = 12.0,
        )

        assertNotNull("massavirran pitää löytyä", result.massFlowKgS)
        assertTrue("massavirran pitää olla positiivinen", result.massFlowKgS!! > 0)
        assertEquals(CopCalculator.MassFlowSource.Generic, result.massFlowSource)
        assertNotNull("COP pitää löytyä", result.cop)
        assertTrue("COP pitää olla positiivinen", result.cop!! > 0)
        assertNotNull("kylmätehon pitää löytyä", result.coolingCapacityKw)
    }

    @Test
    fun `compressor type sets the volumetric efficiency like on the web`() {
        assertEquals(0.90, volumetricEfficiencyFor("scroll"), 1e-9)
        assertEquals(0.90, volumetricEfficiencyFor("rotary"), 1e-9)
        assertEquals(0.90, volumetricEfficiencyFor("twin-rotary"), 1e-9)
        assertEquals(0.80, volumetricEfficiencyFor("reciprocating"), 1e-9)
        assertEquals(0.80, volumetricEfficiencyFor("screw"), 1e-9)
        assertEquals(0.72, volumetricEfficiencyFor(null), 1e-9)
        assertEquals(0.72, volumetricEfficiencyFor(""), 1e-9)
    }

    @Test
    fun `compressor type changes the mass flow of a displacement estimate`() {
        val scroll = Compressor(
            id = "test",
            manufacturer = "Testi",
            model = "Scroll",
            refrigerant = "R410A",
            compressorType = "scroll",
            displacementM3h = 11.7,
        )
        val piston = scroll.copy(compressorType = "reciprocating")
        val unknown = scroll.copy(compressorType = null)
        fun massFlow(compressor: Compressor) = calculator.calculate(
            fluid = "R410A",
            pLowBarG = 3.5,
            pHighBarG = 29.0,
            tSuctionC = 5.0,
            tDischargeC = 45.0,
            tLiquidC = 38.0,
            setup = CopCalculator.CompressorSetup(compressor = compressor),
            electricalPowerKw = 12.0,
        ).massFlowKgS!!
        assertTrue("scroll-koneen massavirran pitää olla suurempi", massFlow(scroll) > massFlow(piston))
        assertTrue("mäntäkoneen massavirran pitää olla suurempi kuin varovainen arvio", massFlow(piston) > massFlow(unknown))
    }

    @Test
    fun `missing compressor yields no mass flow`() {
        val result = calculator.calculate(
            fluid = "R410A",
            pLowBarG = 3.5,
            pHighBarG = 29.0,
            tSuctionC = 5.0,
            tDischargeC = 45.0,
            tLiquidC = 38.0,
            setup = CopCalculator.CompressorSetup(),
            electricalPowerKw = 12.0,
        )
        assertNull("ilman kompressoria massavirtaa ei saa syntyä", result.massFlowKgS)
        assertNull("ilman kompressoria COP:ää ei saa syntyä", result.cop)
        assertTrue(
            "varoitukseen pitää mainita pyyhkäisytilavuus",
            result.warnings.any { it.contains("pyyhkäisytilavuus") },
        )
    }

    @Test
    fun `en12900 coefficients are used when available`() {
        // Testikertoimet: vakioarvoinen massavirta 100 kg/h ja teho 10 kW.
        val massFlowCoefficients = listOf(100.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        val powerCoefficients = listOf(10.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        val compressor = Compressor(
            id = "test",
            manufacturer = "Testi",
            model = "X1",
            refrigerant = "R410A",
            displacementM3h = 11.7,
            massFlowCoefficients = massFlowCoefficients,
            powerCoefficients = powerCoefficients,
            capacityCoefficients = massFlowCoefficients,
        )
        val result = calculator.calculate(
            fluid = "R410A",
            pLowBarG = 3.5,
            pHighBarG = 29.0,
            tSuctionC = 5.0,
            tDischargeC = 45.0,
            tLiquidC = 38.0,
            setup = CopCalculator.CompressorSetup(compressor = compressor),
            electricalPowerKw = 12.0,
        )
        assertEquals(CopCalculator.MassFlowSource.En12900, result.massFlowSource)
        assertEquals(100.0 / 3600.0, result.massFlowKgS!!, 1e-9)
        assertEquals(10.0, result.compressorPowerKw!!, 1e-9)
        // Teoreettinen teho 10 kW, mitattu 12 kW -> poikkeama 20 %.
        assertEquals(0.2, result.powerDeviation!!, 1e-6)
    }

    @Test
    fun `en12900 polynomial evaluates correctly`() {
        // Testaa termit: C1 + C2*te + C3*tc + C4*te^2 + C5*te*tc + ...
        val coefficients = listOf(
            1.0,  // C1
            2.0,  // C2 * te
            3.0,  // C3 * tc
            4.0,  // C4 * te^2
            5.0,  // C5 * te * tc
            6.0,  // C6 * tc^2
            7.0,  // C7 * te^3
            8.0,  // C8 * tc * te^2
            9.0,  // C9 * te * tc^2
            10.0, // C10 * tc^3
        )
        val te = 2.0
        val tc = 3.0
        val expected = 1.0 + 2.0 * te + 3.0 * tc + 4.0 * te * te + 5.0 * te * tc +
            6.0 * tc * tc + 7.0 * te * te * te + 8.0 * tc * te * te +
            9.0 * te * tc * tc + 10.0 * tc * tc * tc
        assertEquals(expected, En12900.evaluate(coefficients, te, tc)!!, 1e-9)
    }

    @Test
    fun `en12900 returns null for incomplete coefficients`() {
        assertNull(En12900.evaluate(listOf(1.0, 2.0), 10.0, 20.0))
    }

    @Test
    fun `volumetric efficiency decreases with pressure ratio`() {
        val low = calculator.effectiveVolumetricEfficiency(0.75, pressureRatio = 3.0)
        val high = calculator.effectiveVolumetricEfficiency(0.75, pressureRatio = 8.0)
        assertTrue("korkealla painesuhteella hyötysuhteen pitää olla pienempi", high < low)
    }

    @Test
    fun `superheat and subcooling are computed from saturation temperatures`() {
        val result = calculator.calculate(
            fluid = "R410A",
            pLowBarG = 3.5,
            pHighBarG = 29.0,
            tSuctionC = 5.0,
            tDischargeC = 45.0,
            tLiquidC = 38.0,
            setup = CopCalculator.CompressorSetup(genericDisplacementM3h = 11.7),
            electricalPowerKw = 12.0,
        )
        assertNotNull(result.superheatK)
        assertNotNull(result.subcoolingK)
        // R410A: matalapaine 3,5 bar(g) -> kylmäis noin -12 C, joten
        // 5 C imukaasu on noin 17 K ylikuuma.
        assertTrue("tulistus ${result.superheatK} pitää olla kohtuullinen", result.superheatK!! in 5.0..30.0)
        assertTrue("alijäähdytys ${result.subcoolingK} pitää olla kohtuullinen", result.subcoolingK!! in 0.0..30.0)
    }
}
