package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kaavion mittariluettelon testit.
 *
 * Mittarit ovat samat kuin bc-smartappin verkko-UI:ssa
 * (R1_MEASUREMENT_DEFINITIONS): sama järjestys, sama avain, sama nimi ja
 * sama yksikkö. Jos web-UI:n mittaristo muuttuu, tämä testi kertoo heti
 * erosta.
 */
class TrendMetricTest {

    /** Web-UI:n mittarit avaimineen, nimineen ja yksikköineen. */
    private val expected = listOf(
        Triple("p_low_barg", "Matalapaine", "bar(g)"),
        Triple("p_high_barg", "Korkeapaine", "bar(g)"),
        Triple("t_suction_c", "Imuputki ennen kompressoria", "°C"),
        Triple("t_discharge_c", "Kuumakaasun lämpötila", "°C"),
        Triple("t_liquid_c", "Nestelinjan lämpötila", "°C"),
        Triple("t_coil_c", "Kennon lämpötila · CH4", "°C"),
        Triple("ilp_t7_indoor_coil_start_c", "T7 · Sisäkennon alkupää", "°C"),
        Triple("ilp_t8_indoor_coil_end_c", "T8 · Sisäkennon loppupää", "°C"),
        Triple("ilp_outdoor_ambient_c", "Ulkoilma · käsin", "°C"),
        Triple("t_expansion_out_c", "Paisuntaventtiilin jälkeen", "°C"),
        Triple("evap_in_c", "Imupuolen neste sisään", "°C"),
        Triple("evap_out_c", "Imupuolen neste ulos", "°C"),
        Triple("evap_air_in_c", "Imupuolen ilma sisään", "°C"),
        Triple("evap_air_out_c", "Imupuolen ilma ulos", "°C"),
        Triple("evap_air_humidity_in_pct", "Imupuolen ilma sisään (kosteus)", "%"),
        Triple("evap_air_humidity_out_pct", "Imupuolen ilma ulos (kosteus)", "%"),
        Triple("evap_coil_c", "Imupuolen kennon lämpötila", "°C"),
        Triple("cond_in_c", "Lauhdutuspuolen neste sisään", "°C"),
        Triple("cond_out_c", "Lauhdutuspuolen neste ulos", "°C"),
        Triple("cond_air_in_c", "Lauhdutuspuolen ilma sisään", "°C"),
        Triple("cond_air_out_c", "Lauhdutuspuolen ilma ulos", "°C"),
        Triple("cond_air_humidity_in_pct", "Lauhdutuspuolen ilma sisään (kosteus)", "%"),
        Triple("cond_air_humidity_out_pct", "Lauhdutuspuolen ilma ulos (kosteus)", "%"),
        Triple("cond_coil_c", "Lauhdutuspuolen kennon lämpötila", "°C"),
        Triple("electrical_power_w", "Sähköteho", "W"),
        Triple("electrical_current_a", "Sähkövirta (AC)", "A"),
        Triple("electrical_voltage_v", "Sähköjännite", "V"),
        Triple("electrical_power_factor", "Tehokerroin", ""),
        Triple("cooling_capacity_kw", "Jäähdytysteho", "kW"),
        Triple("heating_capacity_kw", "Lämpöteho", "kW"),
        Triple("cop", "COP", ""),
    )

    @Test
    fun `metric list matches the web ui definition list`() {
        assertEquals(expected.size, TrendMetric.entries.size)
        expected.forEachIndexed { index, (key, label, unit) ->
            val metric = TrendMetric.entries[index]
            assertEquals(key, metric.key)
            assertEquals(label, metric.label)
            assertEquals(unit, metric.unit)
        }
    }

    @Test
    fun `metric keys are unique`() {
        val keys = TrendMetric.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `metric can be looked up by key`() {
        assertEquals(TrendMetric.TSuctionC, TrendMetric.byKey("t_suction_c"))
        assertEquals(TrendMetric.Cop, TrendMetric.byKey("cop"))
        assertNull(TrendMetric.byKey("tuntematon"))
    }

    @Test
    fun `every metric reads its own value from a history point`() {
        val point = HistoryPoint(
            tMillis = 1_000L,
            cop = 3.4,
            coolingKw = 5.5,
            heatingKw = 6.5,
            electricalKw = 1.8,
            electricalW = 1800.0,
            pLowBarG = 2.1,
            pHighBarG = 12.3,
            tSuctionC = 4.5,
            tDischargeC = 55.5,
            tLiquidC = 30.5,
            tCoilC = 35.5,
            ilpIndoorCoilStartC = 36.5,
            ilpIndoorCoilEndC = 37.5,
            tExpansionOutC = 6.5,
            evapInC = 12.5,
            evapOutC = 8.5,
            evapAirInC = 20.5,
            evapAirOutC = 9.5,
            evapCoilC = 11.5,
            condInC = 28.5,
            condOutC = 33.5,
            condAirInC = 31.5,
            condAirOutC = 41.5,
            condCoilC = 38.5,
        )

        assertEquals(2.1, TrendMetric.PLowBarG.value(point)!!, 0.0001)
        assertEquals(12.3, TrendMetric.PHighBarG.value(point)!!, 0.0001)
        assertEquals(4.5, TrendMetric.TSuctionC.value(point)!!, 0.0001)
        assertEquals(55.5, TrendMetric.TDischargeC.value(point)!!, 0.0001)
        assertEquals(30.5, TrendMetric.TLiquidC.value(point)!!, 0.0001)
        assertEquals(35.5, TrendMetric.TCoilC.value(point)!!, 0.0001)
        assertEquals(36.5, TrendMetric.IlpIndoorCoilStartC.value(point)!!, 0.0001)
        assertEquals(37.5, TrendMetric.IlpIndoorCoilEndC.value(point)!!, 0.0001)
        assertEquals(6.5, TrendMetric.TExpansionOutC.value(point)!!, 0.0001)
        assertEquals(12.5, TrendMetric.EvapInC.value(point)!!, 0.0001)
        assertEquals(8.5, TrendMetric.EvapOutC.value(point)!!, 0.0001)
        assertEquals(20.5, TrendMetric.EvapAirInC.value(point)!!, 0.0001)
        assertEquals(9.5, TrendMetric.EvapAirOutC.value(point)!!, 0.0001)
        assertEquals(11.5, TrendMetric.EvapCoilC.value(point)!!, 0.0001)
        assertEquals(28.5, TrendMetric.CondInC.value(point)!!, 0.0001)
        assertEquals(33.5, TrendMetric.CondOutC.value(point)!!, 0.0001)
        assertEquals(31.5, TrendMetric.CondAirInC.value(point)!!, 0.0001)
        assertEquals(41.5, TrendMetric.CondAirOutC.value(point)!!, 0.0001)
        assertEquals(38.5, TrendMetric.CondCoilC.value(point)!!, 0.0001)
        assertEquals(1800.0, TrendMetric.ElectricalPowerW.value(point)!!, 0.0001)
        assertEquals(5.5, TrendMetric.CoolingCapacityKw.value(point)!!, 0.0001)
        assertEquals(6.5, TrendMetric.HeatingCapacityKw.value(point)!!, 0.0001)
        assertEquals(3.4, TrendMetric.Cop.value(point)!!, 0.0001)
    }

    @Test
    fun `every metric returns null when the point has no value`() {
        val empty = HistoryPoint(tMillis = 1_000L)

        TrendMetric.entries.forEach { metric ->
            assertNull("$metric should be null", metric.value(empty))
        }
    }

    @Test
    fun `electrical power is shown in watts like in the web ui`() {
        assertEquals("W", TrendMetric.ElectricalPowerW.unit)
        assertEquals("kW", TrendMetric.CoolingCapacityKw.unit)
        assertEquals("kW", TrendMetric.HeatingCapacityKw.unit)
        assertEquals("", TrendMetric.Cop.unit)
    }

    @Test
    fun `history points remember every metric value`() {
        val first = HistoryPoint(tMillis = 1_000L, pLowBarG = 2.0, tSuctionC = 5.0)
        val second = HistoryPoint(tMillis = 2_000L, pLowBarG = 2.0, tSuctionC = 5.0)
        val third = HistoryPoint(tMillis = 3_000L, pLowBarG = 2.0, tSuctionC = 6.0)
        val fourth = HistoryPoint(tMillis = 4_000L, pLowBarG = 2.5, tSuctionC = 6.0)

        assertTrue(first.sameValues(second))
        assertTrue(!first.sameValues(third))
        assertTrue(!first.sameValues(fourth))
    }

    @Test
    fun `trend scale adds a margin like the web ui`() {
        val scale = TrendScale.of(listOf(10.0, 20.0))

        assertEquals(8.8, scale.min, 0.0001)
        assertEquals(21.2, scale.max, 0.0001)
        assertEquals(12.4, scale.span, 0.0001)
        // Ylin viiva on maksimi, alin minimi.
        assertEquals(21.2, scale.gridValue(0), 0.0001)
        assertEquals(8.8, scale.gridValue(TrendScale.GRIDLINES), 0.0001)
    }

    @Test
    fun `trend scale keeps a single value visible`() {
        val scale = TrendScale.of(listOf(5.0))

        assertTrue(scale.min < 5.0)
        assertTrue(scale.max > 5.0)
        assertNotNull(scale.span)
    }

    @Test
    fun `legend shows the metric name unit and point count`() {
        assertEquals(
            "Matalapaine (bar(g)) · 12 pistettä",
            TrendChartCopy.legend(TrendMetric.PLowBarG, 12),
        )
        // COP:lla ei ole yksikköä.
        assertEquals("COP · 3 pistettä", TrendChartCopy.legend(TrendMetric.Cop, 3))
    }

    @Test
    fun `source count tells that the points come from the device`() {
        assertEquals("Online anturi 12", TrendChartCopy.sourceCount(12))
    }

    @Test
    fun `chart copy texts match the web ui`() {
        assertEquals("Mittauksen trendi", TrendChartCopy.TITLE)
        assertEquals("Ei vielä mittauspisteitä - aloita mittaus", TrendChartCopy.EMPTY)
        assertEquals("Ei mittauspisteitä tälle ryhmälle", TrendChartCopy.EMPTY_GROUP)
        assertEquals(
            "Mittauksen trendi näyttää kaikkien online-mittarien arvot mittauksen edetessä. " +
                "Samat mittarit jaetaan ryhmiin, joten kaikilla kaavioilla on oma pystyscale. " +
                "Vaaka-akseli on aika, pysty-akseli arvo. Käsin syötetyt arvot eivät kuulu trendiin.",
            TrendChartCopy.EXPLANATION,
        )
    }

    @Test
    fun `clock is formatted in local time`() {
        // 1970-01-01 00:00:00 UTC paikallista aikaa ei voi tietää testissä,
        // joten tarkistetaan vain muotoilu.
        val text = TrendChartCopy.formatClock(0L)
        assertTrue(text.matches(Regex("\\d{2}:\\d{2}:\\d{2}")))
    }
}
