package fi.remonttireitti.r1.testo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testo Smart -yhteyden tilan testit.
 *
 * Käyttäjän ongelma: anturit näkyvät listassa, mutta tilateksti sanoi
 * "ei yhdistetty". Yksittäinen virhe ei saa siis kytkeä yhteyttä pois, ja
 * vanhentuneesta datasta on kerrottava milloin se saapui.
 */
class TestoConnectionStateTest {

    private val start = 1_000_000L

    @Test
    fun `connection is open right after data`() {
        val connection = TestoConnectionState { start }

        connection.markDataReceived(start)

        assertTrue(connection.isConnected(start))
        assertEquals(0L, connection.secondsSinceData(start)!!)
        assertEquals("Yhdetetty", connection.status(start).text)
    }

    @Test
    fun `connection stays open for fifteen seconds`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)

        val later = start + 14_000L

        assertTrue(connection.isConnected(later))
        assertEquals(14L, connection.secondsSinceData(later)!!)
        assertEquals("Yhdetetty · data 14 s sitten", connection.status(later).text)
    }

    @Test
    fun `connection closes when data is older than fifteen seconds`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)

        val later = start + 16_000L

        assertFalse(connection.isConnected(later))
        assertEquals(16L, connection.secondsSinceData(later)!!)
        assertEquals(
            "Ei yhteyttä · viimeisin data 16 s sitten",
            connection.status(later).text,
        )
    }

    @Test
    fun `a single error does not close the connection`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)

        connection.markFailure(start + 1_000L, definitive = true)

        assertTrue(connection.isConnected(start + 1_000L))
        assertEquals("Yhdetetty · data 1 s sitten", connection.status(start + 1_000L).text)
    }

    @Test
    fun `repeated errors close the connection when the data is old`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)

        val later = start + 20_000L
        connection.markFailure(later, definitive = true)
        connection.markFailure(later + 1_000L, definitive = true)

        assertFalse(connection.isConnected(later + 1_000L))
    }

    @Test
    fun `new data reopens the connection`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)
        connection.markFailure(start + 20_000L, definitive = true)
        connection.markFailure(start + 21_000L, definitive = true)
        assertFalse(connection.isConnected(start + 21_000L))

        connection.markDataReceived(start + 22_000L)

        assertTrue(connection.isConnected(start + 22_000L))
    }

    @Test
    fun `explicit disconnect closes the connection`() {
        val connection = TestoConnectionState { start }
        connection.markDataReceived(start)

        connection.markDisconnected(start + 1_000L)

        assertFalse(connection.isConnected(start + 1_000L))
        assertEquals(
            "Ei yhteyttä · viimeisin data 1 s sitten",
            connection.status(start + 1_000L).text,
        )
    }

    @Test
    fun `without any data the status tells there is no connection`() {
        val connection = TestoConnectionState { start }

        assertFalse(connection.isConnected(start))
        assertEquals(null, connection.secondsSinceData(start))
        assertEquals("Ei yhteyttä", connection.status(start).text)
    }

    @Test
    fun `definitive failure is recognised from the error message`() {
        assertTrue(TestoConnectionState.isDefinitiveFailure("Testo Smart -sovellusta ei löydy"))
        assertTrue(
            TestoConnectionState.isDefinitiveFailure(
                "Testo Smart -palvelimeen (10.0.0.5) ei saada yhteyttä",
            ),
        )
        assertFalse(TestoConnectionState.isDefinitiveFailure(null))
        assertFalse(TestoConnectionState.isDefinitiveFailure("aikakatkais"))
    }
}
