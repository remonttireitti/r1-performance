package fi.remonttireitti.r1.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Käyttäjän vaihdon testit.
 *
 * Käyttäjän ongelma: käyttäjän vaihto ei saa pyyhkiä laitteen asetuksia.
 * Laitteen avain, anturikanavien roolit ja Testo Smart -lähde säilyvät,
 * jotta uusi käyttäjä pääsee heti mittaamaan.
 */
class SessionKeysTest {

    /** Avaimet, joita tabletilla on tallennettu käytön aikana. */
    private val storedKeys = listOf(
        SessionKeys.ACCESS_TOKEN,
        SessionKeys.REFRESH_TOKEN,
        SessionKeys.EMAIL,
        SessionKeys.DEVICE_KEY,
        SessionKeys.DEVICE_ID,
        SessionKeys.REGISTERED_USER,
        SessionKeys.TESTO_HOST,
        SessionKeys.LAST_TESTO_HOST,
        SessionKeys.ROLE_PREFIX + "SN-1#Paine",
        SessionKeys.CHANNEL_ROLE_PREFIX + "SN-1#Lämpö",
    )

    @Test
    fun `switching user keeps the device key`() {
        val removed = SessionKeys.keysToRemove(storedKeys)

        assertFalse(removed.contains(SessionKeys.DEVICE_KEY))
        assertFalse(removed.contains(SessionKeys.DEVICE_ID))
        assertFalse(removed.contains(SessionKeys.REGISTERED_USER))
    }

    @Test
    fun `switching user keeps the probe roles`() {
        val removed = SessionKeys.keysToRemove(storedKeys)

        assertFalse(removed.contains(SessionKeys.ROLE_PREFIX + "SN-1#Paine"))
        assertFalse(removed.contains(SessionKeys.CHANNEL_ROLE_PREFIX + "SN-1#Lämpö"))
    }

    @Test
    fun `switching user keeps the Testo source`() {
        val removed = SessionKeys.keysToRemove(storedKeys)

        assertFalse(removed.contains(SessionKeys.TESTO_HOST))
        assertFalse(removed.contains(SessionKeys.LAST_TESTO_HOST))
    }

    @Test
    fun `switching user removes only the login information`() {
        val removed = SessionKeys.keysToRemove(storedKeys)

        assertEquals(
            setOf(SessionKeys.ACCESS_TOKEN, SessionKeys.REFRESH_TOKEN, SessionKeys.EMAIL),
            removed,
        )
    }
}
