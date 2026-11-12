package fi.remonttireitti.r1.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lähetyksen tunnusvaatimukset.
 *
 * Palvelin vaatii jokaisessa lähetyksessä käyttäjän tunnuksen. Pelkkä laitteen
 * `device_key` ei riitä, joten sovellusta ei voi muokkaamalla aloittaa datan
 * lähettämistä ilman kirjautumista.
 */
class IngestAuthTest {

    @Test
    fun `upload carries the logged-in user token`() {
        val headers = ingestHeaders("anon-key", "user-access-token", "a".repeat(64))

        assertEquals("Bearer user-access-token", headers["Authorization"])
        assertEquals("a".repeat(64), headers["x-device-key"])
        assertEquals("anon-key", headers["apikey"])
    }

    @Test
    fun `expired session is reported as a session problem`() {
        val error = ingestError("{\"error\":\"Kirjaudu uudelleen sisään\"}", 401)

        assertEquals(SupabaseErrorKind.Session, error.kind)
        assertEquals(401, error.code)
    }

    @Test
    fun `rejected device key is reported as a device problem`() {
        val error = ingestError("{\"error\":\"Tuntematon laite\"}", 401)

        assertEquals(SupabaseErrorKind.DeviceKey, error.kind)
    }

    @Test
    fun `missing right is reported as a permission problem`() {
        val error = ingestError("{\"error\":\"Sinulla ei ole oikeutta lähettää tämän laitteen dataa\"}", 403)

        assertEquals(SupabaseErrorKind.Permission, error.kind)
        assertTrue(error.message!!.contains("oikeutta"))
    }
}
