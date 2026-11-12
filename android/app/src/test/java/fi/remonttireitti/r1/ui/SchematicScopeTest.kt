package fi.remonttireitti.r1.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Piirikaavion näkymien testit.
 *
 * Näkymä rajautuu piirin omaan alueeseen: kylmäainepiiriin, lämmityspiiriin
 * tai kerupiiriin. Laitetyyppi, jolla ei ole vesipiirejä, käyttää koko
 * laitteen näkymää.
 */
class SchematicScopeTest {

    /** Esimerkkilaite: maalämpöpumppu, jossa on sekä lämmitys- että kerupiiri. */
    private val input = SchematicInput(
        fluid = "R410A",
        equipmentType = "ground_source_hp",
        evapSide = "brine",
        condSide = "water",
        heatingMode = true,
    )

    @Test
    fun `kaikki nakymat ovat kelvollisia`() {
        SchematicScope.entries.forEach { scope ->
            val scene = schematicScene(input, scope)
            assertTrue("$scope: minX < maxX", scene.minX < scene.maxX)
            assertTrue("$scope: height > 0", scene.height > 0)
        }
    }

    @Test
    fun `kylmainenakymassa ei ole hydronista piiria`() {
        val scene = schematicScene(input, SchematicScope.Refrigerant)
        assertNull(scene.anchored)
        assertTrue(scene.showRefrigerant)
        assertEquals(0.0, scene.minX, 0.001)
        assertEquals(1004.0, scene.maxX, 0.001)
        assertEquals(590.0, scene.height, 0.001)
    }

    @Test
    fun `koko nakyma sisaltaa molemmat piirit`() {
        val scene = schematicScene(input, SchematicScope.All)
        assertNotNull(scene.anchored)
        assertTrue(scene.showRefrigerant)
        val anchored = scene.anchored!!
        assertTrue(anchored.heating)
        assertTrue(anchored.collection)
    }

    @Test
    fun `lammitysnakymassa on vain laummityspiiri`() {
        val scene = schematicScene(input, SchematicScope.Heating)
        assertNotNull(scene.anchored)
        assertFalse(scene.showRefrigerant)
        val anchored = scene.anchored!!
        assertTrue(anchored.heating)
        assertFalse(anchored.collection)
        // Rajaus on piirin oma.
        assertEquals(anchored.minX, scene.minX, 0.001)
        assertEquals(anchored.maxX, scene.maxX, 0.001)
        assertTrue(scene.height >= anchored.maxY)
    }

    @Test
    fun `kerunakymassa on vain kerupiiri`() {
        val scene = schematicScene(input, SchematicScope.Collection)
        assertNotNull(scene.anchored)
        assertFalse(scene.showRefrigerant)
        val anchored = scene.anchored!!
        assertFalse(anchored.heating)
        assertTrue(anchored.collection)
        assertEquals(anchored.minX, scene.minX, 0.001)
        assertEquals(anchored.maxX, scene.maxX, 0.001)
        assertTrue(scene.height >= anchored.maxY)
    }

    @Test
    fun `ilmalaitteella on laummityspiiri mutta ei kerupiiria`() {
        val ilma = input.copy(equipmentType = "air_to_water_hp")
        val heating = schematicScene(ilma, SchematicScope.Heating)
        assertNotNull(heating.anchored)
        assertTrue(heating.anchored!!.heating)
        assertFalse(heating.anchored!!.collection)
        // Kerupiiriä ei ole, joten näkymäksi tulee koko laite.
        val collection = schematicScene(ilma, SchematicScope.Collection)
        assertTrue(collection.showRefrigerant)
        assertNotNull(collection.anchored)
        assertTrue(collection.anchored!!.heating)
        assertFalse(collection.anchored!!.collection)
    }

    @Test
    fun `laitteelle jolla ei ole vesipiireja nakymana on koko laite`() {
        val vesiIlma = input.copy(equipmentType = "water_to_air_hp")
        SchematicScope.entries.forEach { scope ->
            val scene = schematicScene(vesiIlma, scope)
            assertTrue("$scope: kylmäainepiiri näkyy", scene.showRefrigerant)
            assertNull("$scope: ei hydronista piiriä", scene.anchored)
        }
    }
}
