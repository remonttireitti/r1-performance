package fi.remonttireitti.r1.testo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lähiverkon skannauksen testit.
 *
 * Skannaus on varavaihtoehto, jolla Testo Smart -palvelin löytyy, jos
 * discovery-broadcast ei tule verkon läpi.
 */
class TestoNetworkScannerTest {

    @Test
    fun `creates candidates for local subnet`() {
        val candidates = TestoNetworkScanner.candidates("192.168.1.42")

        assertEquals(254, candidates.size)
        assertEquals("192.168.1.1", candidates.first())
        assertEquals("192.168.1.254", candidates.last())
    }

    @Test
    fun `keeps prefix of local address`() {
        val candidates = TestoNetworkScanner.candidates("10.4.178.7")

        assertTrue(candidates.all { it.startsWith("10.4.178.") })
        assertEquals("10.4.178.254", candidates.last())
    }

    @Test
    fun `returns empty list for invalid address`() {
        assertTrue(TestoNetworkScanner.candidates("").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("192.168.1").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("not-an-ip").isEmpty())
        assertTrue(TestoNetworkScanner.candidates("192.168.1.x").isEmpty())
    }

    @Test
    fun `scan returns every Testo app in the network`() = runBlocking {
        val found = TestoNetworkScanner.findAll("192.168.1.42") { host ->
            when (host) {
                "192.168.1.10" -> TestoCandidate(host, "33.1.0", listOf(TestoProbe("T115i", "40123456")))
                "192.168.1.20" -> TestoCandidate(
                    host,
                    "33.1.0",
                    listOf(TestoProbe("T115i", "40123456"), TestoProbe("T549i", "51234567")),
                )
                else -> null
            }
        }

        // Kahden Testo Smart -sovelluksen tapauksessa käyttäjä valitsee oikean,
        // joten skannauksen on palautettava molemmat eikä vain ensimmäinen.
        assertEquals(listOf("192.168.1.10", "192.168.1.20"), found.map { it.host })
    }

    @Test
    fun `candidate label shows address sensors and version`() {
        val candidate = TestoCandidate(
            "192.168.1.20",
            "33.1.0",
            listOf(TestoProbe("T115i", "40123456"), TestoProbe("T549i", "51234567")),
        )

        assertEquals("192.168.1.20 · T115i, T549i · v33.1.0", candidate.label)
        assertEquals(listOf("T115i", "T549i"), candidate.probeModels)
    }
}
