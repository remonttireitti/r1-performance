package fi.remonttireitti.r1.testo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testo Smart -kanavien jäsentämisen testit.
 *
 * Teston Smart -sovellus lähettää kanavat avain-arvo-pareina, joissa arvo
 * on merkkijono. Testit varmistavat, että kaikki kanavatyypit (lämpötila,
 * paine, nopeus, virtaus, kosteus, teho) tulkitaan oikein ja yksiköt
 * muunnetaan SI-muotoon.
 */
class TestoChannelsTest {

    @Test
    fun `parses velocity channel from real 405i payload`() {
        // Oikea Testo Smart -asennus lähiverkossa.
        val body = "{\"48917836\":{\"DeviceId\":\"T405i\",\"Serial\":\"48917836\"," +
            "\"Temperature\":\"20,2°C\",\"Velocity\":\"0,03m/s\"}," +
            "\"AppVersion\":\"32.1.8.108231\"}"

        val probe = TestoLiveParser.parse(body).bySerial("48917836")!!

        assertEquals(20.2, TestoLiveParser.temperatureC(probe)!!, 1e-9)
        assertEquals(0.03, TestoLiveParser.velocityMs(probe)!!, 1e-9)
        assertTrue(probe.isFlowProbe)
        assertEquals(2, probe.channels.size)
    }

    @Test
    fun `parses volume flow and humidity channels`() {
        val body = """{"1":{"DeviceId":"T605i","Serial":"1","Temperature":"21,4°C","Humidity":"45,5%","VolumeFlow":"120,5m³/h"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertEquals(45.5, TestoLiveParser.humidityPct(probe)!!, 1e-9)
        assertEquals(120.5, TestoLiveParser.volumeFlowM3h(probe)!!, 1e-9)
    }

    @Test
    fun `converts velocity units to metres per second`() {
        assertEquals(1.0, TestoUnits.velocityToMs(3.6, "km/h"), 1e-9)
        assertEquals(1.0, TestoUnits.velocityToMs(196.85, "ft/min"), 1e-3)
        assertEquals(1.0, TestoUnits.velocityToMs(1.0, "m/s"), 1e-9)
    }

    @Test
    fun `converts volume flow units to cubic metres per hour`() {
        assertEquals(6.0, TestoUnits.volumeFlowToM3h(100.0, "l/min"), 1e-9)
        assertEquals(3.6, TestoUnits.volumeFlowToM3h(1.0, "l/s"), 1e-9)
        assertEquals(3600.0, TestoUnits.volumeFlowToM3h(1.0, "m³/s"), 1e-9)
    }

    @Test
    fun `converts pressure units including vacuum units`() {
        assertEquals(0.001, TestoUnits.pressureToBar(1.0, "mbar"), 1e-9)
        assertEquals(1.0, TestoUnits.pressureToBar(750.06168, "Torr"), 1e-6)
        assertEquals(0.0689476, TestoUnits.pressureToBar(1.0, "psi"), 1e-6)
        assertEquals(0.00133322, TestoUnits.pressureToBar(1000.0, "µmHg"), 1e-8)
    }

    @Test
    fun `gauge pressure becomes absolute with atmosphere`() {
        val body = """{"1":{"DeviceId":"T549i","Serial":"1","PressureT549i":"12,45bar"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!
        val channel = probe.firstOf(ChannelKind.Pressure)!!

        assertEquals(TestoLiveParser.PressureKind.Gauge, TestoLiveParser.pressureKind(channel))
        assertEquals(
            12.45 + TestoLiveParser.ATMOSPHERE_BAR,
            TestoLiveParser.absoluteBar(channel.value!!, TestoLiveParser.PressureKind.Gauge),
            1e-9,
        )
    }

    @Test
    fun `vacuum reading is negative gauge pressure`() {
        // Tyhjennyksen aikana alipainemittari lukee negatiivista gauge-painea.
        val body = "{\"1\":{\"DeviceId\":\"T549i\",\"Serial\":\"1\",\"PressureT549i\":\"\u22120,85bar\"}}"
        val probe = TestoLiveParser.parse(body).bySerial("1")!!
        val channel = probe.firstOf(ChannelKind.Pressure)!!

        assertEquals(-0.85, channel.value!!, 1e-9)
        val absolute = TestoLiveParser.absoluteBar(channel.value!!, TestoLiveParser.pressureKind(channel))
        // 1,01325 bar - 0,85 bar = 0,16325 bar abs eli 163 mbar.
        assertEquals(0.16325, absolute, 1e-9)
    }

    @Test
    fun `unknown channels are kept as they are`() {
        val body = """{"1":{"DeviceId":"TX1i","Serial":"1","SomethingNew":"12,5kV"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        val channel = probe.channels.first()
        assertEquals(ChannelKind.Unknown, channel.kind)
        assertEquals(12.5, channel.value!!, 1e-9)
    }

    @Test
    fun `battery channel is recognised`() {
        val body = """{"1":{"DeviceId":"T115i","Serial":"1","Temperature":"21,4°C","BatteryLevel":"87%"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertEquals(87.0, TestoLiveParser.batteryPct(probe)!!, 1e-9)
    }

    @Test
    fun `missing channels return null`() {
        val body = """{"1":{"DeviceId":"T115i","Serial":"1","Temperature":"21,4°C"}}"""
        val probe = TestoLiveParser.parse(body).bySerial("1")!!

        assertNull(TestoLiveParser.velocityMs(probe))
        assertNull(TestoLiveParser.volumeFlowM3h(probe))
        assertNull(TestoLiveParser.humidityPct(probe))
        assertNull(TestoLiveParser.powerW(probe))
    }
}
