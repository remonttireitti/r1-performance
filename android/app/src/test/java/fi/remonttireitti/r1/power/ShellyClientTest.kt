package fi.remonttireitti.r1.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shelly-mittarin lukemien testit.
 *
 * Mittari voi olla Shelly Pro 3EM (Gen2, RPC-rajapinta) tai Shelly EM3
 * (Gen1, `emeters`-taulukko). Molemmat luetaan samalla tavalla, joten
 * lukemat eivät riipu laiteympärystä.
 */
class ShellyClientTest {

    @Test
    fun `Gen2-vastaus lukee vaiheet ja summat`() {
        val body = """
            {"id":0,"a_current":4.029,"a_voltage":236.1,"a_act_power":951.2,"a_pf":1,
             "b_current":4.027,"b_voltage":236.2,"b_act_power":951.1,"b_pf":1,
             "c_current":3.03,"c_voltage":236.4,"c_act_power":715.4,"c_pf":1,
             "n_current":null,"total_current":11.086,"total_act_power":2617.7,
             "total_aprt_power":2620.1}
        """.trimIndent()

        val data = ShellyData.parse(body)

        assertEquals(2617.7, data.totalPowerW!!, 0.001)
        assertEquals(11.086, data.totalCurrentA!!, 0.001)
        assertEquals(3, data.phases.size)
        assertEquals(236.1, data.phases[0].voltageV!!, 0.001)
        assertEquals(951.2, data.phases[0].powerW!!, 0.001)
        assertEquals(715.4, data.phases[2].powerW!!, 0.001)
    }

    @Test
    fun `JSON-RPC-kaanto hyvaksytaan`() {
        val body = """
            {"id":1,"result":{"a_current":4.029,"a_voltage":236.1,"a_act_power":951.2,
             "a_pf":1,"b_current":4.027,"b_voltage":236.2,"b_act_power":951.1,"b_pf":1,
             "c_current":3.03,"c_voltage":236.4,"c_act_power":715.4,"c_pf":1,
             "total_current":11.086,"total_act_power":2617.7}}
        """.trimIndent()

        val data = ShellyData.parse(body)

        assertEquals(2617.7, data.totalPowerW!!, 0.001)
        assertEquals(3, data.phases.size)
    }

    @Test
    fun `Gen1-vastaus lukee emeters-taulukon`() {
        val body = """
            {"wifi_sta":{"connected":true,"ip":"192.168.50.120"},"relays":[{"ison":false}],
             "emeters":[{"power":261.62,"pf":0.73,"current":1.52,"voltage":234.04,"is_valid":true},
                        {"power":5232.74,"pf":1.00,"current":23.56,"voltage":220.51,"is_valid":true},
                        {"power":852.78,"pf":0.86,"current":4.24,"voltage":231.47,"is_valid":true}],
             "total_power":6347.14,"emeter_n":{"current":0.00}}
        """.trimIndent()

        val data = ShellyData.parse(body)

        assertEquals(3, data.phases.size)
        assertEquals(234.04, data.phases[0].voltageV!!, 0.001)
        assertEquals(23.56, data.phases[1].currentA!!, 0.001)
        assertEquals(852.78, data.phases[2].powerW!!, 0.001)
        assertEquals(0.86, data.phases[2].powerFactor!!, 0.001)
        assertEquals(6347.14, data.totalPowerW!!, 0.001)
        // Gen1 ei ilmoita kokonaisvirtaa, joten se summataan vaiheista.
        assertEquals(29.32, data.totalCurrentA!!, 0.001)
    }

    @Test
    fun `virheellinen vaihe jaa pois`() {
        val body = """
            {"emeters":[{"power":0,"pf":0,"current":0,"voltage":230,"is_valid":false},
                        {"power":100,"pf":1,"current":1,"voltage":230,"is_valid":true},
                        {"power":0,"pf":0,"current":0,"voltage":230,"is_valid":false}],
             "total_power":100}
        """.trimIndent()

        val data = ShellyData.parse(body)

        assertNull(data.phases[0].powerW)
        assertNull(data.phases[0].currentA)
        assertEquals(100.0, data.phases[1].powerW!!, 0.001)
        assertEquals(100.0, data.totalPowerW!!, 0.001)
    }

    @Test
    fun `lukemat muunnetaan yhteiseen mittausmuotoon`() {
        val body = """
            {"a_current":4.029,"a_voltage":236.1,"a_act_power":951.2,"a_pf":1,
             "b_current":4.027,"b_voltage":236.2,"b_act_power":951.1,"b_pf":1,
             "c_current":3.03,"c_voltage":236.4,"c_act_power":715.4,"c_pf":1,
             "total_current":11.086,"total_act_power":2617.7}
        """.trimIndent()

        val electrical = ShellyData.parse(body).toElectrical()

        assertEquals(2.6177, electrical.totalPowerKw, 0.0001)
        assertEquals(0.9512, electrical.powerL1Kw, 0.0001)
        assertEquals(0.7154, electrical.powerL3Kw, 0.0001)
        assertEquals(236.1, electrical.voltageL1, 0.001)
        assertEquals(4.029, electrical.currentL1, 0.001)
        assertEquals(11.086, electrical.totalCurrentA!!, 0.001)
    }

    @Test
    fun `osoite hyvaksytaan vain lähiverkosta`() {
        val client = ShellyClient()
        assertEquals("192.168.50.61", client.validateHost("192.168.50.61"))
        assertEquals("10.0.0.5", client.validateHost("10.0.0.5"))
        runCatching { client.validateHost("8.8.8.8") }
            .onSuccess { throw AssertionError("ulkoverkon osoite pitäisi hylätä") }
        runCatching { client.validateHost("") }
            .onSuccess { throw AssertionError("tyhjä osoite pitäisi hylätä") }
    }

    @Test
    fun `tilaosoitteet rakentuvat oikein`() {
        val client = ShellyClient()
        assertEquals(
            "http://192.168.50.61/rpc/EM.GetStatus?id=0",
            client.statusUrl("192.168.50.61"),
        )
        assertEquals(
            "http://192.168.50.61/status",
            client.legacyStatusUrl("192.168.50.61"),
        )
    }

    @Test
    fun `vastaus joka ei ole objekti hylataan`() {
        runCatching { ShellyData.parse("[1,2,3]") }
            .onSuccess { throw AssertionError("taulukko ei kelpaa vastaukseksi") }
        assertTrue(true)
    }
}
