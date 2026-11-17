package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.power.PowerMeterUdpClient
import fi.remonttireitti.r1.power.ShellyData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pihtien tarkistuksen testit.
 *
 * Rajat ovat samat kuin PC-sovelluksessa: 0,1 A on seis, 0,5 A tai 50 W
 * on kuorma. 1-vaiheessa vain L1 tarkistetaan.
 */
class ClampCheckTest {

    @Test
    fun `tasapainossa olevat vaiheet ovat kunnossa`() {
        val check = clampCheck(balanced(), threePhase = true)
        assertTrue(check.ok)
        assertEquals(CLAMP_OK, check.summary)
        assertTrue(check.phases.all { it.warnings.isEmpty() })
        assertEquals(4.029, check.phases[0].currentA, 0.001)
        assertEquals(951.2, check.phases[0].powerW, 0.05)
    }

    @Test
    fun `shellyn rpc-vaiheet paasevat tarkistukseen`() {
        val body = """
            {"a_current":4.029,"a_voltage":236.1,"a_act_power":951.2,"a_pf":1,
             "b_current":4.027,"b_voltage":236.2,"b_act_power":951.1,"b_pf":1,
             "c_current":3.03,"c_voltage":236.4,"c_act_power":715.4,"c_pf":1,
             "total_current":11.086,"total_act_power":2617.7}
        """.trimIndent()
        val check = clampCheck(ShellyData.parse(body).toElectrical(), threePhase = true)
        assertTrue(check.ok)
        assertEquals(CLAMP_OK, check.summary)
        assertEquals(236.1, check.phases[0].voltageV, 0.001)
        assertEquals(1.0, check.phases[0].powerFactor, 0.001)
    }

    @Test
    fun `negatiivinen pateho on pihti vaarin pain`() {
        val check = clampCheck(
            phases(powerL2Kw = -0.8, currentL2 = 4.0),
            threePhase = true,
        )
        assertFalse(check.ok)
        assertEquals(listOf(CLAMP_REVERSED), check.phases[1].warnings)
        assertTrue(check.phases[0].warnings.isEmpty())
        assertTrue(check.phases[2].warnings.isEmpty())
    }

    @Test
    fun `pieni negatiivinen teho ei ole viela varoitus`() {
        val check = clampCheck(
            phases(powerL1Kw = -0.01, currentL1 = 0.05),
            threePhase = true,
        )
        assertTrue(check.phases[0].warnings.none { it == CLAMP_REVERSED })
    }

    @Test
    fun `kolmivaiheessa tyhja vaihe varoittaa kun muut kantavat kuormaa`() {
        val check = clampCheck(
            phases(currentL2 = 0.02, powerL2Kw = 0.0, currentL3 = 0.0, powerL3Kw = 0.0),
            threePhase = true,
        )
        assertEquals(listOf(CLAMP_NO_CURRENT), check.phases[1].warnings)
        assertEquals(listOf(CLAMP_NO_CURRENT), check.phases[2].warnings)
        assertTrue(check.phases[0].warnings.isEmpty())
    }

    @Test
    fun `0,1 A on seis ja 0,11 A ei ole`() {
        val idle = clampCheck(phases(currentL2 = 0.1, powerL2Kw = 0.0), threePhase = true)
        assertTrue(idle.phases[1].warnings.contains(CLAMP_NO_CURRENT))
        val above = clampCheck(phases(currentL2 = 0.11, powerL2Kw = 0.0), threePhase = true)
        assertFalse(above.phases[1].warnings.contains(CLAMP_NO_CURRENT))
    }

    @Test
    fun `kone seis ei varoita tyhjista vaiheista`() {
        val check = clampCheck(
            phases(
                currentL1 = 0.0, powerL1Kw = 0.0,
                currentL2 = 0.0, powerL2Kw = 0.0,
                currentL3 = 0.0, powerL3Kw = 0.0,
            ),
            threePhase = true,
        )
        assertTrue(check.ok)
        assertEquals(CLAMP_OK, check.summary)
    }

    @Test
    fun `matala tehokerroin kuormalla varoittaa`() {
        val low = clampCheck(phases(powerFactorL1 = 0.4), threePhase = true)
        assertEquals(listOf(CLAMP_LOW_PF), low.phases[0].warnings)
        val limit = clampCheck(phases(powerFactorL1 = 0.5), threePhase = true)
        assertTrue(limit.phases[0].warnings.isEmpty())
        val idle = clampCheck(
            phases(currentL1 = 0.0, powerL1Kw = 0.0, powerFactorL1 = 0.1, currentL2 = 0.0, powerL2Kw = 0.0, currentL3 = 0.0, powerL3Kw = 0.0),
            threePhase = true,
        )
        assertTrue(idle.phases[0].warnings.none { it == CLAMP_LOW_PF })
    }

    @Test
    fun `puuttuva jannite varoittaa`() {
        val check = clampCheck(phases(voltageL3 = 0.0), threePhase = true)
        assertEquals(listOf(CLAMP_NO_VOLTAGE), check.phases[2].warnings)
    }

    @Test
    fun `yksivaiheessa vain L1 tarkistetaan`() {
        val check = clampCheck(
            phases(
                voltageL2 = 0.0,
                currentL2 = 0.0,
                powerL2Kw = -1.2,
                voltageL3 = 0.0,
                currentL3 = 0.0,
                powerL3Kw = 0.0,
            ),
            threePhase = false,
        )
        assertTrue(check.ok)
        assertEquals(CLAMP_OK, check.summary)
        assertTrue(check.phases[0].inScope)
        assertFalse(check.phases[1].inScope)
        assertTrue(check.phases[1].warnings.isEmpty())
        assertTrue(check.phases[2].warnings.isEmpty())
    }

    @Test
    fun `yksivaiheen oma virhe naytetaan`() {
        val check = clampCheck(phases(voltageL1 = 0.0), threePhase = false)
        assertEquals(listOf(CLAMP_NO_VOLTAGE), check.phases[0].warnings)
        assertFalse(check.phases[1].inScope)
    }

    @Test
    fun `esp32n vaihekentat kayvat samaan tarkistukseen`() {
        val reading = PowerMeterUdpClient().parse(
            """{"tp":4.23,"p":4.23,"p1":4.23,"p2":0,"p3":0,"u1":231,"u2":230,"u3":229,"i1":18.2,"i2":0,"i3":0,"pf1":0.94,"pf2":1,"pf3":1}""",
        )
        val check = clampCheck(reading!!, threePhase = true)
        assertEquals(18.2, check.phases[0].currentA, 0.001)
        assertEquals(4230.0, check.phases[0].powerW, 0.05)
        assertTrue(check.phases[0].warnings.isEmpty())
        assertEquals(listOf(CLAMP_NO_CURRENT), check.phases[1].warnings)
        assertEquals(listOf(CLAMP_NO_CURRENT), check.phases[2].warnings)
    }

    private fun balanced() = phases()

    private fun phases(
        currentL1: Double = 4.029,
        currentL2: Double = 4.027,
        currentL3: Double = 3.03,
        voltageL1: Double = 236.1,
        voltageL2: Double = 236.2,
        voltageL3: Double = 236.4,
        powerL1Kw: Double = 0.9512,
        powerL2Kw: Double = 0.9511,
        powerL3Kw: Double = 0.7154,
        powerFactorL1: Double = 1.0,
        powerFactorL2: Double = 1.0,
        powerFactorL3: Double = 1.0,
    ) = ThreePhaseElectrical(
        powerKw = powerL1Kw + powerL2Kw + powerL3Kw,
        voltageL1 = voltageL1,
        voltageL2 = voltageL2,
        voltageL3 = voltageL3,
        currentL1 = currentL1,
        currentL2 = currentL2,
        currentL3 = currentL3,
        powerFactorL1 = powerFactorL1,
        powerFactorL2 = powerFactorL2,
        powerFactorL3 = powerFactorL3,
        totalPowerKw = powerL1Kw + powerL2Kw + powerL3Kw,
        powerL1Kw = powerL1Kw,
        powerL2Kw = powerL2Kw,
        powerL3Kw = powerL3Kw,
        energyWh = 0.0,
    )
}
