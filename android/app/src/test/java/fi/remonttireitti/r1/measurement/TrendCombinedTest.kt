package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Yhdistetyn trendikaavion testit.
 *
 * Logiikka on kopioitu bc-smartappin verkko-UI:n r1Trend-moduulista, joten
 * kaaviot näyttävät samat asiat molemmissa sovelluksissa.
 */
class TrendCombinedTest {

    @Test
    fun `combined chart contains every metric that has device values`() {
        val history = listOf(
            HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0, tSuctionC = 5.0, cop = 3.2),
            HistoryPoint(tMillis = 2_000L, pLowBarG = 2.4, tSuctionC = 5.4, cop = 3.3),
        )

        val series = TrendCombined.build(history)

        assertEquals(listOf("p_low_barg", "t_suction_c", "cop"), series.map { it.key })
        assertEquals(listOf("Matalapaine", "Imuputki ennen kompressoria", "COP"), series.map { it.label })
        assertEquals(2.0, series.first().min, 0.0001)
        assertEquals(2.4, series.first().max, 0.0001)
        assertEquals(2.4, series.first().last!!, 0.0001)
        assertEquals(3.3, series.last().last!!, 0.0001)
    }

    @Test
    fun `manual values are left out of the trend`() {
        val history = listOf(
            HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0),
            HistoryPoint(tMillis = 2_000L, source = TrendGroups.SOURCE_MANUAL, pLowBarG = 9.0),
        )

        val series = TrendCombined.build(history)

        assertEquals(1, series.size)
        assertEquals(1, series.first().points.size)
        assertEquals(2.0, series.first().points.first().value, 0.0001)
    }

    @Test
    fun `colors rotate through the shared palette`() {
        val history = listOf(
            HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0, pHighBarG = 12.0, tSuctionC = 5.0),
        )

        val series = TrendCombined.build(history)

        assertEquals(TrendCombined.COLORS[0], series[0].color)
        assertEquals(TrendCombined.COLORS[1], series[1].color)
        assertEquals(TrendCombined.COLORS[2], series[2].color)
    }

    @Test
    fun `empty history gives an empty chart`() {
        assertTrue(TrendCombined.build(emptyList()).isEmpty())
    }

    @Test
    fun `scale adds a margin like the web ui`() {
        val scale = TrendCombined.scale(listOf(10.0, 20.0))

        assertEquals(8.8, scale.min, 0.0001)
        assertEquals(21.2, scale.max, 0.0001)
        assertEquals(12.4, scale.span, 0.0001)
    }

    @Test
    fun `line breaks at a long gap`() {
        val points = listOf(
            TrendPoint(0L, 1.0),
            TrendPoint(1_000L, 1.1),
            TrendPoint(2_000L, 1.2),
            // Pitkä yötauko: viiva katkeaa.
            TrendPoint(600_000L, 1.3),
            TrendPoint(601_000L, 1.4),
        )

        val segments = TrendCombined.segments(points)

        assertEquals(2, segments.size)
        assertEquals(3, segments[0].size)
        assertEquals(2, segments[1].size)
    }

    @Test
    fun `continuous line stays in one piece`() {
        val points = (0..9).map { TrendPoint(it * 1_000L, it.toDouble()) }

        val segments = TrendCombined.segments(points)

        assertEquals(1, segments.size)
        assertEquals(10, segments.first().size)
    }

    @Test
    fun `time ticks are evenly spaced`() {
        val start = 0L
        val end = 15 * 60_000L

        val ticks = TrendCombined.ticks(start, end)

        assertTrue(ticks.isNotEmpty())
        assertTrue(ticks.all { it in start..end })
        val step = ticks[1] - ticks[0]
        assertTrue(ticks.zipWithNext().all { (a, b) -> b - a == step })
    }

    @Test
    fun `value text uses the finnish decimal comma`() {
        assertEquals("7,48", TrendCombined.valueText(7.4812))
        assertEquals("3,3", TrendCombined.valueText(3.3))
        assertEquals("5", TrendCombined.valueText(5.0))
        assertEquals("—", TrendCombined.valueText(null))
    }

    @Test
    fun `tick label follows the window length`() {
        assertTrue(
            TrendCombined.tickLabel(0L, 60_000L).matches(Regex("\\d{2}:\\d{2}:\\d{2}")),
        )
        assertTrue(
            TrendCombined.tickLabel(0L, 6 * 3_600_000L).matches(Regex("\\d{2}\\.\\d{2} \\d{2}:\\d{2}")),
        )
        assertTrue(
            TrendCombined.tickLabel(0L, 100 * 3_600_000L).matches(Regex("\\d{2}\\.\\d{2}")),
        )
    }

    @Test
    fun `summary tells the metric count`() {
        assertEquals(
            "Online-näytteitä 12 · 3 mittaria samassa kaaviossa · käsin syötetyt arvot eivät mukana",
            TrendChartCopy.summaryCombined(12, 3),
        )
    }

    @Test
    fun `metric without values is not part of the chart`() {
        val history = listOf(HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0))

        val series = TrendCombined.build(history)

        assertNull(series.firstOrNull { it.key == "cop" })
    }
}
