package fi.remonttireitti.r1.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Laitetunnuksen testit.
 *
 * Tunnus on puhdas funktio ANDROID_ID:stä, joten se on sama kaikilla
 * asennuksilla ja samaa koodia käyttävillä sovellusversioilla.
 */
class DeviceIdentityTest {

    @Test
    fun `hardware id has expected format`() {
        val id = DeviceIdentity.hardwareIdFor("test-android-id")

        assertTrue("Väärä muoto: $id", id.matches(Regex("TAB-[0-9a-f]{8}-[0-9a-f]{8}")))
    }

    @Test
    fun `hardware id is stable for same android id`() {
        val first = DeviceIdentity.hardwareIdFor("abc")
        val second = DeviceIdentity.hardwareIdFor("abc")

        assertEquals(first, second)
    }

    @Test
    fun `different android ids give different hardware ids`() {
        assertTrue(
            DeviceIdentity.hardwareIdFor("a") != DeviceIdentity.hardwareIdFor("b"),
        )
    }

    @Test
    fun `instance id is the second half of the digest`() {
        val id = DeviceIdentity.hardwareIdFor("test-android-id")
        val instance = id.substringAfterLast('-')

        assertEquals(8, instance.length)
        assertEquals(instance.lowercase(), instance)
    }
}
