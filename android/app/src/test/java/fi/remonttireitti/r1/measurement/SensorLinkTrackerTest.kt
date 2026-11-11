package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Anturikanavan yhteyden laadun testit.
 *
 * Käyttäjä haluaa nähdä, kuinka tuore lukema on ja montako kertaa
 * yhteys on katkennut. Yksittäinen puuttuva päivitys kirjataan katkoksi,
 * ja paluu kasvattaa uudelleenyhdistymisten määrää.
 */
class SensorLinkTrackerTest {

    private val start = 1_000_000L

    @Test
    fun `fresh reading is stable with zero dropouts`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(presentKeys = setOf("P1"), nowMillis = start)

        val status = tracker.status("P1", start)

        assertEquals(0L, status.ageSeconds)
        assertEquals(0, status.dropoutCount)
        assertEquals(0, status.reconnectCount)
        assertEquals(SensorStability.Good, status.stability)
        assertEquals("0 s sitten · 0 katkoa · 0 paluuta · vakaa", status.text)
    }

    @Test
    fun `age is reported in seconds`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(presentKeys = setOf("P1"), nowMillis = start)

        val status = tracker.status("P1", start + 4_200L)

        assertEquals(4L, status.ageSeconds)
        assertEquals(SensorStability.Good, status.stability)
    }

    @Test
    fun `a missing update counts as a dropout and a return as a reconnect`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(presentKeys = setOf("P1", "P2"), nowMillis = start)
        tracker.observe(presentKeys = setOf("P2"), nowMillis = start + 1_000L)

        val dropped = tracker.status("P1", start + 1_000L)
        assertEquals(1, dropped.dropoutCount)
        assertEquals(0, dropped.reconnectCount)
        assertEquals(SensorStability.Lost, dropped.stability)

        tracker.observe(presentKeys = setOf("P1", "P2"), nowMillis = start + 2_000L)
        val back = tracker.status("P1", start + 2_000L)
        assertEquals(1, back.dropoutCount)
        assertEquals(1, back.reconnectCount)
        assertEquals(SensorStability.Good, back.stability)
    }

    @Test
    fun `repeated dropouts mark a fresh link unstable`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(setOf("P1"), nowMillis = start)
        tracker.observe(emptySet(), nowMillis = start + 1_000L)
        tracker.observe(setOf("P1"), nowMillis = start + 2_000L)
        tracker.observe(emptySet(), nowMillis = start + 3_000L)
        tracker.observe(setOf("P1"), nowMillis = start + 4_000L)

        val status = tracker.status("P1", start + 4_000L)
        assertEquals(2, status.dropoutCount)
        assertEquals(2, status.reconnectCount)
        assertEquals(SensorStability.Unstable, status.stability)
        assertEquals("0 s sitten · 2 katkoa · 2 paluuta · epävakaa", status.text)
    }

    @Test
    fun `stale data expires into a dropout without a new snapshot`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(setOf("P1"), nowMillis = start)
        tracker.expireStale(nowMillis = start + 16_000L)

        val status = tracker.status("P1", start + 16_000L)
        assertEquals(16L, status.ageSeconds)
        assertEquals(1, status.dropoutCount)
        assertEquals(SensorStability.Lost, status.stability)
        assertEquals("16 s sitten · 1 katkoa · 0 paluuta · katkennut", status.text)
    }

    @Test
    fun `expireStale does not count the same gap twice`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(setOf("P1"), nowMillis = start)
        tracker.expireStale(nowMillis = start + 16_000L)
        tracker.expireStale(nowMillis = start + 20_000L)

        assertEquals(1, tracker.status("P1", start + 20_000L).dropoutCount)
    }

    @Test
    fun `unknown channel has no reading`() {
        val tracker = SensorLinkTracker { start }
        val status = tracker.status("P1", start)

        assertNull(status.ageSeconds)
        assertEquals(SensorStability.Lost, status.stability)
        assertEquals("ei lukemaa · 0 katkoa · 0 paluuta · katkennut", status.text)
    }

    @Test
    fun `a known channel without a value is not counted as a dropout`() {
        val tracker = SensorLinkTracker { start }
        tracker.observe(
            presentKeys = emptySet(),
            knownKeys = setOf("P1"),
            nowMillis = start,
        )

        val status = tracker.status("P1", start)
        assertNull(status.ageSeconds)
        assertEquals(0, status.dropoutCount)
        assertEquals("ei lukemaa · 0 katkoa · 0 paluuta · katkennut", status.text)
    }
}
