package fi.remonttireitti.r1.legacy

import fi.remonttireitti.r1.measurement.Hydronic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kylmäpiirin kaavion datapolun testit.
 *
 * Kaavio piirtyy Canvasilla, joten piirrosta ei voi testata ilman laitetta.
 * Nämä testit tarkistavat sen, että kaavion syötteet ovat kelvollisia myös
 * tyhjällä datalla ja että lämmitys- ja kerupiirit valitaan samalla tavalla
 * kuin modernissa sovelluksessa.
 */
class R1CircuitModelTest {

    /**
     * Tyhjä kaavio ei saa rikkoa piirrosta.
     */
    @Test
    fun emptyModelIsRenderable() {
        val model = R1CircuitModel()
        val circuits = Hydronic.build(
            model.equipmentType,
            model.evapSide,
            model.condSide,
            1004.0,
        )
        // Tyhjä kaavio näyttää vain lämmityspiirin.
        assertEquals(1, circuits.size)
        assertEquals("LÄMMITYSPIIRI", circuits.first().title)
    }

    /**
     * Ilma-vesilämpöpumpulla on lämmityspiiri mutta ei keruupiiriä.
     */
    @Test
    fun airToWaterShowsHeatingCircuit() {
        val model = R1CircuitModel(equipmentType = "air_to_water_hp")
        val circuits = Hydronic.build(
            model.equipmentType,
            model.evapSide,
            model.condSide,
            1004.0,
        )
        assertEquals(1, circuits.size)
        assertTrue(circuits.first().symbols.isNotEmpty())
    }

    /**
     * Maalämpöpumpulla näkyvät sekä lämmitys- että kerupiiri.
     */
    @Test
    fun groundSourceShowsBothCircuits() {
        val circuits = Hydronic.build("ground_source_hp", "brine", "water", 1004.0)
        assertEquals(2, circuits.size)
        assertEquals("LÄMMITYSPIIRI", circuits[0].title)
        assertEquals("KERUUPIIRI", circuits[1].title)
    }
}
