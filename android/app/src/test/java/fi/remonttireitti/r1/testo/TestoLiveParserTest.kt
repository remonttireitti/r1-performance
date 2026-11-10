package fi.remonttireitti.r1.testo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testo Smart -sovelluksen live-datan jäsentämisen testit.
 *
 * Testo palauttaa arvot merkkijonoina, joten jäsentäjän on osattava
 * käsitellä yksikkö, desimaalierotin ja virheelliset arvot.
 */
class TestoLiveParserTest {

    @Test
    fun `parses live data with pressure and temperature probes`() {
        val body = """
            {
              "40123456": {"DeviceId":"T115i","Serial":"40123456","Temperature":"21.4°C"},
              "51234567": {"DeviceId":"T549i","Serial":"51234567","DifferentialPressure":"12.35hPa"},
              "AppVersion":"33.1.0"
            }
        """.trimIndent()

        val data = TestoLiveParser.parse(body)

        assertEquals(2, data.probes.size)
        assertEquals("33.1.0", data.appVersion)

        val temp = data.bySerial("40123456")
        assertNotNull(temp)
        assertEquals("T115i", temp!!.model)
        assertTrue(temp.isTemperatureProbe)
        assertEquals(21.4, TestoLiveParser.temperatureC(temp)!!, 1e-9)

        val pressure = data.bySerial("51234567")
        assertNotNull(pressure)
        assertTrue(pressure!!.isPressureProbe)
        // 12,35 hPa = 0,01235 bar(g) (1 bar = 1000 hPa)
        assertEquals(0.01235, TestoLiveParser.pressureBarG(pressure)!!, 1e-9)
    }

    @Test
    fun `handles finnish decimal comma`() {
        val body = """
            {"40123456": {"DeviceId":"T115i","Serial":"40123456","Temperature":"21,4°C"}}
        """.trimIndent()

        val data = TestoLiveParser.parse(body)
        val probe = data.bySerial("40123456")!!
        assertEquals(21.4, TestoLiveParser.temperatureC(probe)!!, 1e-9)
    }

    @Test
    fun `converts pressure units to bar`() {
        fun pressureFrom(unit: String, value: String): Double? {
            val body =
                """{"1":{"DeviceId":"T549i","Serial":"1","DifferentialPressure":"$value$unit"}}"""
            val probe = TestoLiveParser.parse(body).bySerial("1")!!
            return TestoLiveParser.pressureBarG(probe)
        }

        assertEquals(1.5, pressureFrom("bar", "1.5")!!, 1e-9)
        assertEquals(1.5, pressureFrom("hPa", "1500")!!, 1e-9)
        assertEquals(1.5, pressureFrom("kPa", "150")!!, 1e-9)
        assertEquals(0.015, pressureFrom("mbar", "15")!!, 1e-9)
        assertEquals(1.5, pressureFrom("Pa", "150000")!!, 1e-9)
    }

    @Test
    fun `returns null for missing channels`() {
        val body = """{"1":{"DeviceId":"T115i","Serial":"1","Temperature":"21.4°C"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertNull(TestoLiveParser.pressureBarG(probe))
        assertNull(TestoLiveParser.batteryPct(probe))
    }

    @Test
    fun `rejects invalid values`() {
        // Testo näyttää virheelliset arvot merkillä --- tai xxx.
        assertNull(TestoLiveParser.parseNumeric("---"))
        assertNull(TestoLiveParser.parseNumeric("xxx"))
        assertNull(TestoLiveParser.parseNumeric(""))
        assertNull(TestoLiveParser.parseNumeric("°C"))
    }

    @Test
    fun `parses numeric value with unit`() {
        val parsed = TestoLiveParser.parseNumeric("21.4°C")!!
        assertEquals(21.4, parsed.first, 1e-9)
        assertEquals("°C", parsed.third)

        val withSeparator = TestoLiveParser.parseNumeric("12,35hPa")!!
        assertEquals(12.35, withSeparator.first, 1e-9)
        assertEquals("hPa", withSeparator.third)
    }

    @Test
    fun `handles negative temperatures`() {
        val body = """{"1":{"DeviceId":"T115i","Serial":"1","Temperature":"-5,3°C"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!
        assertEquals(-5.3, TestoLiveParser.temperatureC(probe)!!, 1e-9)
    }

    @Test
    fun `returns empty data for malformed json`() {
        assertEquals(0, TestoLiveParser.parse("not json").probes.size)
        assertEquals(0, TestoLiveParser.parse("").probes.size)
    }

    @Test
    fun `identifies pressure and temperature probe types`() {
        val body = """
            {
              "1": {"DeviceId":"T115i","Serial":"1","Temperature":"21.4°C"},
              "2": {"DeviceId":"T549i","Serial":"2","DifferentialPressure":"12.35hPa"},
              "3": {"DeviceId":"T510i","Serial":"3","DifferentialPressure":"0.5hPa"}
            }
        """.trimIndent()

        val data = TestoLiveParser.parse(body)
        assertEquals(1, data.temperatureProbes.size)
        assertEquals(2, data.pressureProbes.size)
    }

    // ------------------------------------------------------- oikea laite-data

    @Test
    fun `parses real 549i payload from testo smart`() {
        // Oikea Testo Smart -asennus lähiverkossa, versio 32.1.8.
        // Kanavan nimi on "PressureT549i" ja yksikkö bar (suhteellinen
        // paine ilmanpaineeseen nähden). Miinus on Unicode U+2212 ja
        // desimaalierotin on pilkku.
        val body = "{\"47025034\":{\"DeviceId\":\"T549i\"," +
            "\"PressureT549i\":\"\u22120,13bar\",\"Serial\":\"47025034\"}," +
            "\"AppVersion\":\"32.1.8.108231\"}"

        val data = TestoLiveParser.parse(body)

        assertEquals(1, data.probes.size)
        assertEquals("32.1.8.108231", data.appVersion)

        val probe = data.bySerial("47025034")!!
        assertEquals("T549i", probe.model)
        assertTrue(probe.isPressureProbe)
        assertEquals(-0.13, TestoLiveParser.pressureBarG(probe)!!, 1e-9)
        assertEquals(
            TestoLiveParser.PressureKind.Gauge,
            TestoLiveParser.pressureKind(probe),
        )
    }

    @Test
    fun `parses unicode minus sign`() {
        // U+2212 (matemaattinen miinus) kuten Testo Smart kirjoittaa
        // suomalaisessa kielessä.
        assertEquals(-0.13, TestoLiveParser.parseNumeric("\u22120,13bar")!!.first, 1e-9)
        assertEquals(-5.4, TestoLiveParser.parseNumeric("\u22125,4\u00B0C")!!.first, 1e-9)
        assertEquals("bar", TestoLiveParser.parseNumeric("\u22120,13bar")!!.third)
    }

    @Test
    fun `parses en dash and non breaking space`() {
        assertEquals(-1.5, TestoLiveParser.parseNumeric("\u20131,5bar")!!.first, 1e-9)
        assertEquals(21.4, TestoLiveParser.parseNumeric("21,4\u00A0\u00B0C")!!.first, 1e-9)
    }

    @Test
    fun `bar readings are gauge pressure`() {
        val body = """{"1":{"DeviceId":"T549i","Serial":"1","PressureT549i":"12,45bar"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertEquals(12.45, TestoLiveParser.pressureBarG(probe)!!, 1e-9)
        assertEquals(
            TestoLiveParser.PressureKind.Gauge,
            TestoLiveParser.pressureKind(probe),
        )
    }

    @Test
    fun `differential pressure channel stays differential`() {
        val body = """{"1":{"DeviceId":"T510i","Serial":"1","DifferentialPressure":"12,35hPa"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertEquals(
            TestoLiveParser.PressureKind.Differential,
            TestoLiveParser.pressureKind(probe),
        )
        assertEquals(0.01235, TestoLiveParser.pressureBarG(probe)!!, 1e-9)
    }
}
