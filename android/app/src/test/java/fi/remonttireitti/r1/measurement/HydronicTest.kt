package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lämmitys- ja lähtevän piirin sijottelun testit.
 *
 * Sama logiikka kuin verkkokäyttöliittymässä ja PC-sovelluksessa: piirit
 * päätetään laitetyypistä. Maalämpöpumpulla on lämmitys- ja keruupiiri,
 * ilma- ja poistoilmalämpöpumpulla vain lämmityspiiri.
 */
class HydronicTest {

    @Test
    fun `maalampopumppu nayttaa lammityspiirin ja keruupiirin`() {
        val circuits = Hydronic.build("ground_source_hp", "brine", "water", 1004.0)
        assertEquals(2, circuits.size)
        assertEquals("LÄMMITYSPIIRI", circuits[0].title)
        assertEquals("KERUUPIIRI", circuits[1].title)
        val heating = circuits[0].symbols
        assertTrue(heating.any { it.kind == HydronicSymbolKind.THREE_WAY_VALVE })
        assertTrue(heating.any { it.kind == HydronicSymbolKind.DHW_TANK })
        assertTrue(heating.any { it.kind == HydronicSymbolKind.CIRCULATION_PUMP })
        assertTrue(heating.any { it.kind == HydronicSymbolKind.FLOW_RESISTANCE })
        assertTrue(heating.any { it.kind == HydronicSymbolKind.BUFFER_TANK })
        // Keruupiirissä on vain kiertopumppu: nestelasi on kylmäaineputkessa
        // ja läpivirtausvastus kuuluu lämmitysverkkoon.
        val source = circuits[1].symbols
        assertEquals(1, source.size)
        assertEquals(HydronicSymbolKind.CIRCULATION_PUMP, source[0].kind)
    }

    @Test
    fun `ilmalampopumppu nayttaa vain lammityspiirin`() {
        val circuits = Hydronic.build("air_to_water_hp", "air", "water", 1004.0)
        assertEquals(1, circuits.size)
        assertEquals("heating", circuits[0].id)
    }

    @Test
    fun `poistoilmalampopumppu nayttaa vain lammityspiirin`() {
        val circuits = Hydronic.build("exhaust_air_hp", "direct", "water", 1004.0)
        assertEquals(1, circuits.size)
        assertEquals("heating", circuits[0].id)
    }

    @Test
    fun `vesi ilmalampopumppu ei saa vesipiireja`() {
        assertEquals(0, Hydronic.build("water_to_air_hp", "water", "air", 1004.0).size)
    }

    @Test
    fun `ilmalaite ei saa vesipiireja`() {
        assertEquals(0, Hydronic.build(null, "air", "air", 1004.0).size)
        assertEquals(0, Hydronic.build("chiller", "water", "water", 1004.0).size)
    }

    @Test
    fun `osat eivat mene paallekkain ja piirit erilleen`() {
        val circuits = Hydronic.build("ground_source_hp", "brine", "water", 1004.0)
        val heating = circuits[0]
        val supply = heating.symbols.filter { it.line == "supply" }.sortedBy { it.x }
        for (index in 1 until supply.size) {
            assertTrue(supply[index].x >= supply[index - 1].x + supply[index - 1].w)
        }
        // Paisuntunesäiliö on paluulinjalla.
        val returned = heating.symbols.filter { it.line == "return" }
        assertEquals(1, returned.size)
        assertEquals(HydronicSymbolKind.BUFFER_TANK, returned[0].kind)
        assertEquals("PAISUNTUNESÄILIÖ", returned[0].label)
        assertTrue(kotlin.math.abs(returned[0].y + returned[0].h / 2 - heating.returnY) < 0.001)
        val source = circuits[1]
        val heatingBottom = heating.symbols.maxOf { it.y + it.h }
        val sourceTop = source.symbols.minOf { it.y }
        assertTrue(sourceTop > heatingBottom)
    }
}
