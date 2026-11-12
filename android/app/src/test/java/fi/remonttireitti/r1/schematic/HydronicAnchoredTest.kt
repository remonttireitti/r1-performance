package fi.remonttireitti.r1.schematic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lämmitys- ja kerupiirin kiinnityksen testit.
 *
 * Sama logiikka kuin verkkokäyttöliittymässä (bc-smartapp: r1Hydronic.ts) ja
 * PC-sovelluksessa: lämmitys lähtee lauhduttimen alemmasta vesiputkesta ja
 * palaa ylempään, keruu lähtee höyrystimen alemmasta liitoksesta.
 */
class HydronicAnchoredTest {

    /**
     * Piirustus samoilla koordinaateilla kuin kylmäainepiiri.
     *
     * @param heating lämmityspiiri
     * @param collection keruupiiri
     * @param options piirin valinnat
     * @return piirustus tai null
     */
    private fun drawing(
        heating: Boolean = true,
        collection: Boolean = false,
        options: HydronicOptions = HydronicOptions.Default,
    ): HydronicDrawing? = HydronicAnchored.layout(
        HydronicLayoutInput(
            heating = heating,
            collection = collection,
            options = options,
            evapOut = HydronicPoint(134.0, 348.0),
            evapIn = HydronicPoint(134.0, 292.0),
            evapFaceX = 168.0,
            condOut = HydronicPoint(870.0, 348.0),
            condIn = HydronicPoint(870.0, 292.0),
            condFaceX = 836.0,
            heatingMedium = "VESI",
            collectionMedium = "KERUULIUOS",
        ),
    )

    @Test
    fun `laitetyyppi paattaa piirit`() {
        assertEquals(true to true, HydronicAnchored.policy("ground_source_hp"))
        assertEquals(true to false, HydronicAnchored.policy("air_to_water_hp"))
        assertEquals(true to false, HydronicAnchored.policy("exhaust_air_hp"))
        assertEquals(false to false, HydronicAnchored.policy("water_to_air_hp"))
        assertEquals(false to false, HydronicAnchored.policy(null))
    }

    @Test
    fun `ilmalaitteelle ei piirreta vesipiireja`() {
        assertNull(drawing(heating = false, collection = false))
    }

    @Test
    fun `lammitys lahtee lauhduttimen alemmasta putkesta ja palaa ylempaan`() {
        val result = drawing(heating = true)
        assertNotNull(result)
        val pipes = result!!.pipes
        // Lämmin lähtö: lauhduttimen oikealta puolelta vaakasuunnassa.
        assertTrue(pipes.any { it.tone == "supply" && it.x1 == 836.0 && it.y1 == 348.0 })
        // Viileä paluu: ylempältä liitoksestä.
        assertTrue(pipes.any { it.tone == "return" && it.x1 == 836.0 && it.y1 == 292.0 })
        // Lämmityksen lähtö on alempana kuin paluu.
        assertTrue(pipes.first { it.tone == "supply" && it.x1 == 836.0 }.y1 > 292.0)
    }

    @Test
    fun `lammityspiirin arvolaatikot ovat lauhduttimen puolella`() {
        val result = drawing(heating = true)!!
        val keys = result.boxes.map { it.key }
        assertTrue(keys.contains("cond_out_c"))
        assertTrue(keys.contains("cond_in_c"))
        assertTrue(keys.contains("cond_flow"))
        // Keruupiirin laatikot eivät näy, kun keruupiiriä ei ole.
        assertFalse(keys.contains("evap_out_c"))
        // ULOS on alempana kuin SISÄÄN.
        val out = result.boxes.first { it.key == "cond_out_c" }
        val inn = result.boxes.first { it.key == "cond_in_c" }
        assertTrue(out.y > inn.y)
    }

    @Test
    fun `keruupiiri lahtee hoyrystimen alemmasta liitoksesta`() {
        val result = drawing(heating = false, collection = true)!!
        assertTrue(result.pipes.any { it.tone == "supply" && it.x1 == 168.0 && it.y1 == 348.0 })
        assertTrue(result.pipes.any { it.tone == "return" && it.x1 == 168.0 && it.y1 == 292.0 })
        assertTrue(result.symbols.any { it.kind == "ground_collector" })
        assertTrue(result.boxes.any { it.key == "evap_flow" })
    }

    @Test
    fun `oletusvalinnat piirtavat pumpun ja laammityspiirin`() {
        val result = drawing(heating = true)!!
        assertTrue(result.symbols.any { it.kind == "circulation_pump" })
        assertTrue(result.symbols.any { it.kind == "heat_emitter" })
        // Ilman käyttöveden varaajaa ei ole teetä eikä venttiiliä.
        assertFalse(result.symbols.any { it.kind == "dhw_tank" })
        assertFalse(result.symbols.any { it.kind == "three_way_valve" })
    }

    @Test
    fun `kayttovesivaraaja tuo teen ja 3-tieventtiilin`() {
        val options = HydronicOptions(heatingPump = true, dhwTank = true, dhwMode = "fresh_water_coil")
        val result = drawing(heating = true, options = options)!!
        assertTrue(result.symbols.any { it.kind == "dhw_tank" && it.dhwMode == "fresh_water_coil" })
        assertTrue(result.symbols.any { it.kind == "three_way_valve" })
        assertTrue(result.joints.isNotEmpty())
        assertTrue(result.boxes.any { it.key == "dhw_supply_c" })
    }

    @Test
    fun `neliporainen puskuri tuo lämmitysvirtaaman laatikkon`() {
        val options = HydronicOptions(heatingPump = true, buffer = "four_port")
        val result = drawing(heating = true, options = options)!!
        assertTrue(result.symbols.any { it.kind == "buffer_tank" && it.role == "buffer-four" })
        assertTrue(result.boxes.any { it.key == "heat_circuit_flow" })
    }

    @Test
    fun `lapivirtausvastus naytyy vain pyydettaessa`() {
        assertFalse(drawing(heating = true)!!.symbols.any { it.kind == "flow_resistance" })
        val options = HydronicOptions(heatingPump = true, flowHeater = true)
        assertTrue(drawing(heating = true, options = options)!!.symbols.any { it.kind == "flow_resistance" })
    }

    @Test
    fun `osat eivat mene paallekkain`() {
        val result = drawing(heating = true, collection = true)!!
        val supply = result.symbols
            .filter { it.role == "heating-pump" || it.role == "emitter" }
            .sortedBy { it.x }
        assertTrue(supply.size >= 2)
        supply.zipWithNext { first, second ->
            assertTrue(first.x + first.w <= second.x)
        }
    }

    @Test
    fun `piirin valinnat luetaan projektin hydronic-sarakkeesta`() {
        val options = HydronicAnchored.parseOptions(
            mapOf(
                "heating_pump" to true,
                "flow_heater" to true,
                "dhw_tank" to true,
                "dhw_mode" to "fresh_water_coil",
                "buffer" to "four_port",
            ),
        )
        assertTrue(options.heatingPump)
        assertTrue(options.flowHeater)
        assertTrue(options.dhwTank)
        assertEquals("fresh_water_coil", options.dhwMode)
        assertEquals("four_port", options.buffer)
        assertTrue(options.fourPortBuffer)
        // Puuttuvat arvot pitävät kiertopumpun päällä.
        assertTrue(HydronicAnchored.parseOptions(null).heatingPump)
        assertEquals("none", HydronicAnchored.parseOptions(mapOf("buffer" to "virhe")).buffer)
    }
}
