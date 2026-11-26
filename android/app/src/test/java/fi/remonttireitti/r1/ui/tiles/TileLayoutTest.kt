package fi.remonttireitti.r1.ui.tiles

import org.junit.Assert.assertEquals
import org.junit.Test

class TileLayoutTest {
    @Test
    fun defaultLayoutKeepsPreviousSectionsInOrder() {
        assertEquals(
            listOf(TileType.Gauges, TileType.Readings, TileType.Readiness, TileType.ManualInput, TileType.Results),
            TileLayouts.default().tiles.map { it.type },
        )
    }

    @Test
    fun jsonRoundTripAndFallback() {
        val layout = TileLayouts.add(TileLayouts.default(), TileType.Value, "LowPressure")
        assertEquals(layout, TileLayouts.decode(TileLayouts.encode(layout)))
        assertEquals(TileLayouts.default(), TileLayouts.decode("{rikki"))
        assertEquals(TileLayouts.default(), TileLayouts.decode(null))
    }

    @Test
    fun moveResizeRemove() {
        var layout = TileLayouts.default()
        layout = TileLayouts.move(layout, "results", -10)
        assertEquals("results", layout.tiles.first().id)
        layout = TileLayouts.cycleSize(layout, "results")
        assertEquals(TileSize.Tall, layout.tiles.first().size)
        layout = TileLayouts.remove(layout, "results")
        assertEquals(4, layout.tiles.size)
    }

    @Test
    fun rowsPackBySizeWithoutCoordinates() {
        val tiles = listOf(
            TileConfig("a", TileType.Value, "LowPressure"),
            TileConfig("b", TileType.Value, "HighPressure", TileSize.Tall),
            TileConfig("c", TileType.Value, "cop"),
            TileConfig("w", TileType.Trend, size = TileSize.Wide),
            TileConfig("d", TileType.Value, "SuctionTemperature"),
        )
        assertEquals(
            listOf(listOf("a", "b"), listOf("c"), listOf("w"), listOf("d")),
            TileLayouts.rows(tiles, 2).map { row -> row.map { it.id } },
        )
    }
}
