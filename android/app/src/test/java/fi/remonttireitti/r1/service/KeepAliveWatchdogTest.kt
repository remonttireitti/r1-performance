package fi.remonttireitti.r1.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Vartijan toiminta: päänäkymä käynnistetään uudelleen, jos mittaus on
 * käynnissä mutta mittauksen merkkiä ei ole tullut.
 */
class KeepAliveWatchdogTest {

    @Test
    fun `mittaus ei ole kaynnissa - ei kaynnisteta`() {
        val status = KeepAliveStatus(measuring = false)

        val needs = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = 0L,
            now = 1_000L,
        )

        assertFalse(needs)
    }

    @Test
    fun `mittaus kaynnissa ja merkki tuore - ei kaynnisteta`() {
        val status = KeepAliveStatus(measuring = true)
        val now = 1_000_000L

        val needs = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = now - 10_000L,
            now = now,
        )

        assertFalse(needs)
    }

    @Test
    fun `mittaus kaynnissa ja merkki vanhentunut - kaynnistetaan`() {
        val status = KeepAliveStatus(measuring = true)
        val now = 1_000_000L

        val needs = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = now - KeepAliveWatchdog.DEFAULT_TIMEOUT_MS - 1_000L,
            now = now,
        )

        assertTrue(needs)
    }

    @Test
    fun `merkki ei ole koskaan tullut - kaynnistetaan`() {
        val status = KeepAliveStatus(measuring = true)

        val needs = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = 0L,
            now = 1_000L,
        )

        assertTrue(needs)
    }

    @Test
    fun `vanhenemisaika voidaan ylittaa juuri tasan`() {
        val status = KeepAliveStatus(measuring = true)
        val now = 1_000_000L

        val needs = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = now - KeepAliveWatchdog.DEFAULT_TIMEOUT_MS,
            now = now,
        )

        assertFalse(needs)
    }
}
