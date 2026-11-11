package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Trendi-ryhmien testit.
 *
 * Jaottelu on sama kuin bc-smartappin verkko-UI:ssa: kylmäaine, höyrystinpuoli,
 * lauhdutuspuoli, sähkö ja laskenta. Käsin syötetyt arvot eivät kuulu trendiin.
 */
class TrendGroupsTest {

    /** Piste, jossa on kylmäaineen, sähkön ja laskettuja arvoja. */
    private fun point(t: Long, manual: Boolean = false) = HistoryPoint(
        tMillis = t,
        source = if (manual) TrendGroups.SOURCE_MANUAL else TrendGroups.SOURCE_DEVICE,
        pLowBarG = 2.0,
        pHighBarG = 12.0,
        tSuctionC = 5.0,
        evapAirInC = 20.0,
        condAirOutC = 40.0,
        electricalW = 1800.0,
        coolingKw = 5.5,
        heatingKw = 6.5,
        cop = 3.4,
    )

    @Test
    fun `metrics are grouped by section and unit`() {
        val groups = TrendGroups.build(listOf(point(1_000L)))

        assertEquals(
            listOf(
                "refrigerant|bar(g)",
                "refrigerant|°C",
                "evap|°C",
                "cond|°C",
                "electrical|W",
                "calculated|kW",
                "calculated|",
            ),
            groups.map { it.id },
        )
        assertEquals("Kylmäaine", groups[0].title)
        assertEquals("bar(g)", groups[0].unit)
        assertEquals("Höyrystinpuoli", groups[2].title)
        assertEquals("Sähkö", groups[4].title)
        assertEquals("Laskenta", groups[5].title)
    }

    @Test
    fun `every metric with data is included automatically`() {
        val groups = TrendGroups.build(listOf(point(1_000L)))
        val keys = groups.flatMap { group -> group.series.map { it.metric.key } }

        assertTrue(keys.contains("p_low_barg"))
        assertTrue(keys.contains("t_suction_c"))
        assertTrue(keys.contains("evap_air_in_c"))
        assertTrue(keys.contains("cond_air_out_c"))
        assertTrue(keys.contains("electrical_power_w"))
        assertTrue(keys.contains("cooling_capacity_kw"))
        assertTrue(keys.contains("heating_capacity_kw"))
        assertTrue(keys.contains("cop"))
    }

    @Test
    fun `metrics without data are left out`() {
        val groups = TrendGroups.build(listOf(HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0)))

        assertEquals(1, groups.size)
        assertEquals(listOf("p_low_barg"), groups[0].series.map { it.metric.key })
    }

    @Test
    fun `manually entered values are not part of the trend`() {
        val groups = TrendGroups.build(listOf(point(1_000L, manual = true)))

        assertTrue(groups.isEmpty())
    }

    @Test
    fun `device values are kept when manual values are mixed in`() {
        val groups = TrendGroups.build(
            listOf(
                point(1_000L),
                point(2_000L, manual = true),
            ),
        )

        val series = groups.first { it.id == "refrigerant|bar(g)" }.series
        // Kaksi painemittaria, mutta vain laitteen pisteet.
        assertEquals(2, series.size)
        series.forEach { assertEquals(1, it.points.size) }
    }

    @Test
    fun `empty history produces no groups`() {
        assertTrue(TrendGroups.build(emptyList()).isEmpty())
    }

    @Test
    fun `group heading shows the unit except for cop`() {
        val groups = TrendGroups.build(listOf(point(1_000L)))

        assertEquals("Kylmäaine (bar(g))", groups[0].heading())
        assertEquals("Laskenta (kW)", groups[5].heading())
        assertEquals("Laskenta", groups[6].heading())
    }

    @Test
    fun `series colours rotate like in the web ui`() {
        assertEquals(TrendGroups.COLORS[0], TrendGroups.colorFor(0))
        assertEquals(TrendGroups.COLORS[1], TrendGroups.colorFor(1))
        assertEquals(TrendGroups.COLORS[0], TrendGroups.colorFor(TrendGroups.COLORS.size))
    }

    @Test
    fun `summary tells the sample and group counts`() {
        val groups = TrendGroups.build(listOf(point(1_000L)))
        val sampleCount = groups.sumOf { group -> group.allPoints().size }

        assertEquals(
            "Online-näytteitä $sampleCount · ${groups.size} mittariryhmää · " +
                "käsin syötetyt arvot eivät mukana",
            TrendChartCopy.summary(sampleCount, groups.size),
        )
    }
}
