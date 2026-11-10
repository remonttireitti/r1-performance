package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mittauksen historian testit.
 *
 * Historia on kaavion pohja: pisteitä lisätään vain mittauksen ollessa
 * käynnissä ja vanhin poistuu, kun enimmäismäärä ylittyy.
 */
class SampleHistoryTest {

    @Test
    fun `history keeps the points in order from oldest to newest`() {
        val history = SampleHistory()

        history.add(HistoryPoint(tMillis = 1_000L, cop = 3.0))
        history.add(HistoryPoint(tMillis = 2_000L, cop = 3.5))

        val points = history.points()
        assertEquals(2, points.size)
        assertEquals(1_000L, points.first().tMillis)
        assertEquals(2_000L, points.last().tMillis)
    }

    @Test
    fun `oldest points are removed when the maximum is exceeded`() {
        val history = SampleHistory(maxPoints = 3)

        repeat(5) { index ->
            history.add(HistoryPoint(tMillis = 1_000L * (index + 1)))
        }

        val points = history.points()
        assertEquals(3, points.size)
        assertEquals(3_000L, points.first().tMillis)
        assertEquals(5_000L, points.last().tMillis)
    }

    @Test
    fun `latest returns the newest point and null for an empty history`() {
        val history = SampleHistory()
        assertNull(history.latest)

        history.add(HistoryPoint(tMillis = 1_000L, cop = 2.0))
        history.add(HistoryPoint(tMillis = 2_000L, cop = 4.0))

        assertNotNull(history.latest)
        assertEquals(2_000L, history.latest!!.tMillis)
        assertEquals(4.0, history.latest!!.cop!!, 0.0001)
    }

    @Test
    fun `clear empties the history`() {
        val history = SampleHistory()
        history.add(HistoryPoint(tMillis = 1_000L))

        history.clear()

        assertTrue(history.points().isEmpty())
        assertNull(history.latest)
    }

    @Test
    fun `points with the same values are recognised`() {
        val first = HistoryPoint(tMillis = 1_000L, cop = 3.0, coolingKw = 5.0)
        val second = HistoryPoint(tMillis = 2_000L, cop = 3.0, coolingKw = 5.0)
        val third = HistoryPoint(tMillis = 3_000L, cop = 3.1, coolingKw = 5.0)

        assertTrue(first.sameValues(second))
        assertTrue(!first.sameValues(third))
    }

    @Test
    fun `trend metric reads the value of the selected series`() {
        val point = HistoryPoint(
            tMillis = 1_000L,
            cop = 3.2,
            coolingKw = 6.0,
            heatingKw = 7.0,
            electricalKw = 1.9,
            electricalW = 1900.0,
            evapAirInC = 20.0,
            evapAirOutC = 8.0,
            condAirInC = 30.0,
            condAirOutC = 40.0,
        )

        assertEquals(3.2, TrendMetric.Cop.value(point)!!, 0.0001)
        assertEquals(6.0, TrendMetric.CoolingCapacityKw.value(point)!!, 0.0001)
        assertEquals(7.0, TrendMetric.HeatingCapacityKw.value(point)!!, 0.0001)
        assertEquals(1900.0, TrendMetric.ElectricalPowerW.value(point)!!, 0.0001)
        assertEquals(20.0, TrendMetric.EvapAirInC.value(point)!!, 0.0001)
        assertEquals(8.0, TrendMetric.EvapAirOutC.value(point)!!, 0.0001)
        assertEquals(30.0, TrendMetric.CondAirInC.value(point)!!, 0.0001)
        assertEquals(40.0, TrendMetric.CondAirOutC.value(point)!!, 0.0001)
    }
}
