package fi.remonttireitti.r1.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `toisen laitteen tunnus luetaan jaksosta`() {
        val body = """[{"id":"jakso-1","device_id":"laite-2","started_at":"2026-11-14T12:00:00.000Z"}]"""

        val session = OpenRecordingSessionParser.parse(body)

        assertEquals("laite-2", session?.deviceId)
        assertTrue(RecordingSessionGuard.isForeign(session?.deviceId, "laite-1"))
        assertFalse(RecordingSessionGuard.isForeign(session?.deviceId, "laite-2"))
        assertEquals(
            "Tallennus käynnissä laitteella PC-varasto",
            RecordingSessionGuard.message("PC-varasto"),
        )
    }

    @Test
    fun `laitteen nimi tulee nimesta tai laitetunnuksesta`() {
        assertEquals("Varaston PC", DeviceLabelParser.parse("""[{"name":"Varaston PC","hardware_id":"PC-1"}]"""))
        assertEquals("PC-1", DeviceLabelParser.parse("""[{"name":"","hardware_id":"PC-1"}]"""))
        assertNull(DeviceLabelParser.parse("""[{"name":null}]"""))
        assertFalse(RecordingSessionGuard.isForeign(null, "laite-1"))
        assertFalse(RecordingSessionGuard.isForeign("", "laite-1"))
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
