package fi.remonttireitti.r1.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Käynnistyksen jälkeisen palautuksen testit.
 *
 * Päätöslogiikka on erotettu Androidista, joten se voidaan testata
 * ilman laitetta. Tärkeintä on, ettei sähkökatkon jälkeen mitään
 * tallenneta väärään jaksoon eikä mitään jää puolitiehen.
 */
class StartupRecoveryTest {

    // -------------------------------------------------------- jakson palautus

    @Test
    fun `avoin tallennusjakso palautetaan kaynnistyksen jalkeen`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = true,
                openRecordingSessionId = "jakso-1",
            ),
        )

        assertTrue(decision.resumeMeasurement)
        assertEquals("jakso-1", decision.recordingSessionId)
        assertFalse(decision.needsManualStart)
    }

    @Test
    fun `sama jakso ei luoda uutta`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = true,
                openRecordingSessionId = "jakso-1",
                currentRecordingSessionId = "jakso-1",
            ),
        )

        assertTrue(decision.resumeMeasurement)
        assertEquals("jakso-1", decision.recordingSessionId)
        assertFalse(decision.needsManualStart)
    }

    @Test
    fun `tyhja jakson tunnus käsitellaan puuttuvana`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = true,
                openRecordingSessionId = "   ",
            ),
        )

        assertNull(decision.recordingSessionId)
        assertTrue(decision.resumeMeasurement)
        assertFalse(decision.needsManualStart)
    }

    // ------------------------------------------------------ mittauksen jatko

    @Test
    fun `mittaus jatkuu vaikka tallennusjaksoa ei ole`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = true,
                openRecordingSessionId = null,
            ),
        )

        assertTrue(decision.resumeMeasurement)
        assertNull(decision.recordingSessionId)
        assertFalse(decision.needsManualStart)
    }

    @Test
    fun `ilman mittausta kayttaja aloittaa käsin`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = false,
                openRecordingSessionId = null,
            ),
        )

        assertFalse(decision.resumeMeasurement)
        assertNull(decision.recordingSessionId)
        assertTrue(decision.needsManualStart)
    }

    // ------------------------------------------------------------- turvallisuus

    @Test
    fun `ilman kirjautumista mitään ei aloiteta`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = false,
                hasProject = true,
                measurementWasRunning = true,
                openRecordingSessionId = "jakso-1",
            ),
        )

        assertFalse(decision.resumeMeasurement)
        assertNull(decision.recordingSessionId)
        assertTrue(decision.needsManualStart)
    }

    @Test
    fun `ilman projektia tallennusjaksoa ei palauteta`() {
        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = false,
                measurementWasRunning = false,
                openRecordingSessionId = null,
            ),
        )

        assertFalse(decision.resumeMeasurement)
        assertNull(decision.recordingSessionId)
        assertTrue(decision.needsManualStart)
    }

    @Test
    fun `palautus ei koskaan kaada tai jata puolitiehen`() {
        // Tyhjä tilanne ei saa aiheuttaa poikkeusta.
        val decision = StartupRecovery.decide(StartupSituation(false, false, false))

        assertFalse(decision.resumeMeasurement)
        assertTrue(decision.needsManualStart)
        assertTrue(decision.reason.isNotBlank())
    }
}

/**
 * Etukäteispalvelun ilmoitustekstin testit.
 */
class KeepAliveStatusTextTest {

    @Test
    fun `otsikko kertoo mittauksesta`() {
        assertEquals("R1 Mittari mittaa", KeepAliveStatusText.TITLE)
    }

    @Test
    fun `yhteys pilveen ok kun yhteys toimii`() {
        val text = KeepAliveStatusText.status(
            KeepAliveStatus(measuring = true, cloudConnected = true, pendingReadings = 0),
        )

        assertEquals("Yhteys pilveen OK", text)
    }

    @Test
    fun `odottaa pilvea kun yhteys puuttuu`() {
        val text = KeepAliveStatusText.status(
            KeepAliveStatus(measuring = true, cloudConnected = false, pendingReadings = 0),
        )

        assertEquals("Odottaa pilveä", text)
    }

    @Test
    fun `jonossa olevat naytteet näytetään`() {
        val text = KeepAliveStatusText.status(
            KeepAliveStatus(measuring = true, cloudConnected = true, pendingReadings = 12),
        )

        assertEquals("Yhteys pilveen OK · Jonossa 12 näytettä", text)
    }

    @Test
    fun `tyhja jonko ei näy tilassa`() {
        val text = KeepAliveStatusText.status(
            KeepAliveStatus(measuring = false, cloudConnected = true, pendingReadings = 0),
        )

        assertFalse(text.contains("Jonossa"))
    }
}
