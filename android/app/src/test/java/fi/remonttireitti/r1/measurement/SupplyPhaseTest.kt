package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Syöttövaiheen ja mittausmenetelmän testit.
 *
 * Syöttövaihe tulee verkkokäyttöliittymästä, joten sovellus vain lukee
 * sitä projektista. Menetelmä kertoo käyttäjälle, miten mitataan.
 */
class SupplyPhaseTest {

    @Test
    fun vaiheLuetaanProjektinKoodista() {
        assertEquals(SupplyPhase.SinglePhase, SupplyPhase.fromProjectCode("single_phase"))
        assertEquals(SupplyPhase.ThreePhase, SupplyPhase.fromProjectCode("three_phase"))
    }

    @Test
    fun tuntematonVaiheLasketaanKolmivaiheiseksi() {
        // Puuttuva arvo ei saa jäädä arvailun varaan: kolme vaihetta on
        // turvallisempi oletus kuin yksi.
        assertEquals(SupplyPhase.ThreePhase, SupplyPhase.fromProjectCode(null))
        assertEquals(SupplyPhase.ThreePhase, SupplyPhase.fromProjectCode(""))
        assertEquals(SupplyPhase.ThreePhase, SupplyPhase.fromProjectCode("oops"))
    }

    @Test
    fun kolmevaiheinenTestoMittaaYhdenVaiheen() {
        val label = SupplyPhase.ThreePhase.methodLabel(ElectricalSource.Testo)
        assertTrue(label.contains("Testo"))
        assertTrue(label.contains("tasapain"))
    }

    @Test
    fun yksivaiheinenTestoOnKokoKoneenTeho() {
        val label = SupplyPhase.SinglePhase.methodLabel(ElectricalSource.Testo)
        assertTrue(label.contains("koko koneen teho"))
    }

    @Test
    fun shellyMittaaKaikkiVaiheetEristiin() {
        val label = SupplyPhase.ThreePhase.methodLabel(ElectricalSource.Shelly)
        assertTrue(label.contains("Shelly"))
        assertTrue(label.contains("kolme"))
    }

    @Test
    fun yksivaiheinenShellyKayttaaVaihettaC() {
        val label = SupplyPhase.SinglePhase.methodLabel(ElectricalSource.Shelly)
        assertTrue(label.contains("C/L3"))
    }

    @Test
    fun esp32KolmevaiheessaSummataanVaiheet() {
        val label = SupplyPhase.ThreePhase.methodLabel(ElectricalSource.Esp32)
        assertTrue(label.contains("summataan"))
    }
}
