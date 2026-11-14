package fi.remonttireitti.r1.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Avoimen tallennusjakson parsinnan testit.
 *
 * Palvelin palauttaa listan käynnissä olevista jaksosta. Parsinta on
 * erotettu verkkohauusta, joten sitä voi testata ilman verkkoa.
 */
class OpenRecordingSessionParserTest {

    @Test
    fun `avoin jakso parsitaan tunnuksineen`() {
        val body = """[{"id":"jakso-1","started_at":"2026-11-14T12:00:00.000Z"}]"""

        val session = OpenRecordingSessionParser.parse(body)

        assertNotNull(session)
        assertEquals("jakso-1", session?.id)
        assertNotNull(session?.startedAtMillis)
    }

    @Test
    fun `aloitusaika parsitaan epoch-millisekunteina`() {
        val body = """[{"id":"jakso-1","started_at":"2026-11-14T12:00:00.000Z"}]"""

        val session = OpenRecordingSessionParser.parse(body)

        // 2026-11-14T12:00:00Z
        assertEquals(1794657600000L, session?.startedAtMillis)
    }

    @Test
    fun `tyhja lista tarkoittaa ettei jaksoa ole auki`() {
        assertNull(OpenRecordingSessionParser.parse("[]"))
    }

    @Test
    fun `virheellinen vastaus ei kaada`() {
        assertNull(OpenRecordingSessionParser.parse(""))
        assertNull(OpenRecordingSessionParser.parse("{\"id\":"))
        assertNull(OpenRecordingSessionParser.parse("ei jsonia lainkaan"))
    }

    @Test
    fun `aloitusaika puuttuu mutta tunnus kelpaa`() {
        val body = """[{"id":"jakso-1"}]"""

        val session = OpenRecordingSessionParser.parse(body)

        assertNotNull(session)
        assertEquals("jakso-1", session?.id)
        assertNull(session?.startedAtMillis)
    }

    @Test
    fun `virheellinen aikaleima ei kaada`() {
        val body = """[{"id":"jakso-1","started_at":"eivasta-aikaa"}]"""

        val session = OpenRecordingSessionParser.parse(body)

        assertNotNull(session)
        assertEquals("jakso-1", session?.id)
        assertNull(session?.startedAtMillis)
    }
}
