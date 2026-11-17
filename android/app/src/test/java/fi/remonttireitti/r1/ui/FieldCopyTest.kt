package fi.remonttireitti.r1.ui

import fi.remonttireitti.r1.measurement.Assessment
import fi.remonttireitti.r1.measurement.AssessmentLevel
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SensorStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kenttäkäytön tekstien testit.
 *
 * Nämä eivät käynnistä mittausta eivätkä verkkoa: ne varmistavat, että
 * tyhjät rivit katoavat, tallennustila on yksi ja verkkovirhe ei näytä
 * raakaa osoitetta ensimmäisenä.
 */
class FieldCopyTest {

    @Test
    fun `tallennus pois päältä on yksi tila`() {
        assertEquals("Ei tallenneta", recordingLabel(false, 95))
    }

    @Test
    fun `tallennus näyttää minuutit ja sekunnit`() {
        assertEquals("Tallennus käynnissä 03:05", recordingLabel(true, 185))
        assertEquals("Tallennus käynnissä 00:00", recordingLabel(true, 0))
    }

    @Test
    fun `yli tunnin tallennus näyttää tunnit`() {
        assertEquals("Tallennus käynnissä 1:01:01", recordingLabel(true, 3661))
    }

    @Test
    fun `valmiusrivit ovat kiinteässä järjestyksessä`() {
        val rows = readiness(
            projectName = null,
            loading = false,
            testoConnected = false,
            testoStatus = "Ei yhteyttä",
            electricalConnected = false,
            electricalRequired = true,
            electricalDetail = "Ei yhteyttä",
            cloudConnected = false,
        )
        assertEquals(
            listOf(ReadyId.Project, ReadyId.Testo, ReadyId.Electrical, ReadyId.Cloud),
            rows.map { it.id },
        )
        assertTrue(rows.all { it.tone == ReadyTone.Missing })
        assertEquals(
            listOf("Mittausprojekti", "Testo-anturit", "Sähkömittari", "Nettiyhteys (pilvi)"),
            missingReadyTitles(rows),
        )
    }

    @Test
    fun `valmis projekti on vihreä ja käyttämätön sähkömittari harmaa`() {
        val rows = readiness(
            projectName = "Kohde A",
            loading = false,
            testoConnected = true,
            testoStatus = "Yhdistetty",
            electricalConnected = false,
            electricalRequired = false,
            electricalDetail = "",
            cloudConnected = true,
        )
        assertEquals(ReadyTone.Ready, rows[0].tone)
        assertEquals("Kohde A", rows[0].status)
        assertEquals(ReadyTone.Ready, rows[1].tone)
        assertEquals(ReadyTone.Idle, rows[2].tone)
        assertEquals(ReadyTone.Ready, rows[3].tone)
        assertTrue(missingReadyTitles(rows).isEmpty())
    }

    @Test
    fun `tyhjät laskentarivit piilotetaan ja ryhmät säilyvät`() {
        val lines = metricLines(
            MetricInput(
                powerKw = 2.5,
                superheatK = 6.0,
                evapCapacityKw = 4.0,
            ),
        )
        assertEquals(listOf("Sähköteho", "Tulistus", "Ilmapuolen teho"), lines.map { it.label })
        assertEquals(ResultGroup.Power, lines[0].group)
        assertEquals(ResultGroup.Circuit, lines[1].group)
        assertEquals(ResultGroup.Air, lines[2].group)
        assertTrue(lines.none { it.value.contains("—") || it.value == "-" })
    }

    @Test
    fun `ilman lukemia tulostaulu on tyhjä`() {
        assertTrue(metricLines(MetricInput()).isEmpty())
    }

    @Test
    fun `kylmäainemäärä näkyy vain kun se poikkeaa`() {
        val under = metricLines(MetricInput(undercharged = true))
        assertEquals("vajaa", under.single().value)
        val over = metricLines(MetricInput(overcharged = true))
        assertEquals("ylitäyttynä", over.single().value)
        assertTrue(metricLines(MetricInput()).none { it.label == "Kylmäaineen määrä" })
    }

    @Test
    fun `rajauslaatikot kasautuvat yhdeksi puutelistaksi`() {
        val view = presentAssessments(
            listOf(
                Assessment(
                    AssessmentLevel.Limitation,
                    "Analyysi ei ole palvelimelta",
                    "Palvelinta ei ole tavoitettu. Alla on tabletin oma pikakartoitus.",
                ),
                Assessment(
                    AssessmentLevel.Limitation,
                    "Arvio on osittainen",
                    "Puuttuu: imupaine, korkeapaine, imukaasu. Puuttuvaa lukemaa ei korvata nollalla.",
                ),
                Assessment(
                    AssessmentLevel.Limitation,
                    "Energiatasapainon tarkistus ei ole käytettävissä",
                    "Lämmitystilassa tarkistus ohitettiin.",
                ),
                Assessment(
                    AssessmentLevel.Warning,
                    "Tulistus 14 K",
                    "Arvo poikkeaa vertailusta.",
                ),
            ),
            "Analyysi ei ole saatavilla palvelimelta · näytetään tabletin pikakartoitus",
        )
        assertTrue(view.quickLook)
        assertTrue(view.banner.startsWith("Pikakatsaus"))
        assertEquals(
            listOf("imupaine", "korkeapaine", "imukaasu", "Energiatasapainon tarkistus ei ole käytettävissä"),
            view.missing,
        )
        assertEquals(listOf("Tulistus 14 K"), view.cards.map { it.title })
    }

    @Test
    fun `palvelimen analyysi ei ole pikakatsaus`() {
        val view = presentAssessments(
            listOf(
                Assessment(AssessmentLevel.Note, "Tulistus 6 K", "Vertailualueella."),
            ),
            "Analyysi laskettu palvelimella · sama moottori kuin bc-smartappissa",
        )
        assertFalse(view.quickLook)
        assertTrue(view.missing.isEmpty())
        assertEquals(1, view.cards.size)
    }

    @Test
    fun `nimipalveluvirhe ei näy raakana`() {
        val raw = "Unable to resolve host \"qvqmemeexberatbqxivw.supabase.co\": No address associated with hostname"
        val error = friendlyError(raw, ErrorPlace.Cloud)
        assertEquals(CLOUD_OFFLINE_HINT, error?.summary)
        assertEquals(raw, error?.detail)
        assertTrue(error!!.summary != error.detail)
    }

    @Test
    fun `testo- ja mittarivirhe saavat oman tekstin`() {
        val timeout = "failed to connect: timeout"
        assertTrue(friendlyError(timeout, ErrorPlace.Testo)!!.summary.contains("Testo Smart"))
        assertTrue(friendlyError(timeout, ErrorPlace.Meter)!!.summary.contains("Sähkömittari"))
    }

    @Test
    fun `suomenkielinen huomautus säilyy`() {
        val text = "Valitse mittausprojekti ennen tallennuksen aloittamista."
        val error = friendlyError(text, ErrorPlace.Cloud)
        assertEquals(text, error?.summary)
        assertEquals(text, error?.detail)
    }

    @Test
    fun `sahkotehon laatta lukee saman tehon kuin tulostaulu`() {
        val sensors = SensorSnapshot(electricalPowerKw = 1.0)
        // Anturikartta ei tunne sähkötehoa. Shellyn kokonaisteho on effectivePowerKw.
        assertNull(SensorStatus.valueOf(ProbeRole.ElectricalPower, sensors))
        assertEquals(2.62, liveRoleValue(ProbeRole.ElectricalPower, sensors, 2.62)!!, 1e-9)
        assertEquals(0.0, liveRoleValue(ProbeRole.ElectricalPower, SensorSnapshot(), 0.0)!!, 0.0)
        assertNull(liveRoleValue(ProbeRole.ElectricalPower, SensorSnapshot(), null))
        assertEquals(4.4, liveRoleValue(ProbeRole.LowPressure, SensorSnapshot(pLowBarG = 4.4), 2.62)!!, 1e-9)
    }

    @Test
    fun `valmiusrivi sanoo puutteet yhdella rivilla`() {
        val rows = readiness(
            projectName = null,
            loading = false,
            testoConnected = true,
            testoStatus = "Yhdistetty",
            electricalConnected = false,
            electricalRequired = true,
            electricalDetail = "Ei yhteyttä",
            cloudConnected = true,
        )
        assertEquals("Puuttuu: Mittausprojekti, Sähkömittari", readinessStripText(rows))
        val ready = readiness(
            projectName = "Kohde",
            loading = false,
            testoConnected = true,
            testoStatus = "Yhdistetty",
            electricalConnected = true,
            electricalRequired = true,
            electricalDetail = "Shelly",
            cloudConnected = true,
        )
        assertEquals("Valmis", readinessStripText(ready))
    }

    @Test
    fun `profiilin nimi seuraa pc-sovelluksen jakoa`() {
        assertEquals("Kylmä- ja pakastekoneikot", webProfileLabel("cold_room", true))
        assertEquals("Ilma-ilmalämpöpumppu (jäähdytys)", webProfileLabel("air_to_air_hp", false))
        assertEquals("Täysi kylmäpiiri + nesteet", webProfileLabel("ground_source_hp", true))
        assertEquals(
            "Ilma-ilmalämpöpumppu (jäähdytys)",
            webProfileLabel("ground_source_hp", false),
        )
    }
}
