package fi.remonttireitti.r1.legacy

import fi.remonttireitti.r1.schematic.HydronicAnchored
import fi.remonttireitti.r1.schematic.HydronicDrawing
import fi.remonttireitti.r1.schematic.HydronicLayoutInput
import fi.remonttireitti.r1.schematic.HydronicOptions
import fi.remonttireitti.r1.schematic.HydronicPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
     * Piirustus kaavion sisällön mukaan.
     *
     * @param value kaavion sisältö
     * @return piirustus tai null
     */
    private fun drawing(value: R1CircuitModel): HydronicDrawing? {
        val (heating, collection) = HydronicAnchored.policy(value.equipmentType)
        if (!heating && !collection) return null
        return HydronicAnchored.layout(
            HydronicLayoutInput(
                heating = heating,
                collection = collection,
                options = HydronicOptions.Default,
                evapOut = HydronicPoint(134.0, 348.0),
                evapIn = HydronicPoint(134.0, 292.0),
                evapFaceX = 168.0,
                condOut = HydronicPoint(870.0, 348.0),
                condIn = HydronicPoint(870.0, 292.0),
                condFaceX = 836.0,
                heatingMedium = "VESI",
                collectionMedium = if (value.evapSide == "brine") "KERUULIUOS" else "VESI",
            ),
        )
    }

    /**
     * Tyhjä kaavio ei saa rikkoa piirrosta.
     */
    @Test
    fun emptyModelIsRenderable() {
        val model = R1CircuitModel()
        // Laitetyyppiä ei ole tiedossa, joten piirejä ei piirretä.
        assertNull(drawing(model))
    }

    /**
     * Ilma-vesilämpöpumpulla on lämmityspiiri mutta ei keruupiiriä.
     */
    @Test
    fun airToWaterShowsHeatingCircuit() {
        val model = R1CircuitModel(equipmentType = "air_to_water_hp")
        val result = drawing(model)
        assertNotNull(result)
        assertTrue(result!!.heating)
        assertEquals(false, result.collection)
        assertTrue(result.symbols.isNotEmpty())
    }

    /**
     * Maalämpöpumpulla näkyvät sekä lämmitys- että kerupiiri.
     */
    @Test
    fun groundSourceShowsBothCircuits() {
        val result = drawing(R1CircuitModel(equipmentType = "ground_source_hp"))
        assertNotNull(result)
        assertTrue(result!!.heating)
        assertTrue(result.collection)
        assertTrue(result.symbols.any { it.kind == "heat_emitter" })
        assertTrue(result.symbols.any { it.kind == "ground_collector" })
    }
}
