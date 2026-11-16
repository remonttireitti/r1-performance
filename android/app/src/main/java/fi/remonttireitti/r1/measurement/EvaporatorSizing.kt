package fi.remonttireitti.r1.measurement

import java.util.Locale
import kotlin.math.abs

/**
 * Alimitoitettu höyrystin kylmiö- ja pakastinkoneikossa.
 *
 * Ilmahöyrystimellä ilma kulkee suoraan kylmäaineen läpi, joten ilman ja
 * höyrystymislämpötilan ero kertoo suoraan lämmönsiirron tehokkuudesta.
 * Yli 12 K eron kohdella höyrystin ei jaksa jäähdyttää ilmaa kompressorin
 * pumppaustehon vaatimalla tasolla.
 *
 * Vian laatu erotetaan imutulistuksen ja alijäähdytyksen avulla:
 *
 * 1. **Heikentynyt lämmönsiirto** – suuri lähestymislämpö ja matala
 *    imutulistus: lämpö ei siirry ilmapuolelta kylmäaineelle (jäinen kenno
 *    tai puhallinvika).
 * 2. **Kylmäainevajaus tai tukos** – suuri lähestymislämpö ja suuri
 *    imutulistus: kylmäaineen syöttö ei riitä tai se on tukossa.
 * 3. **Mitoitusvirhe** – suuri lähestymislämpö ja normaali imutulistus:
 *    höyrystin on liian pieni kompressoriin nähden.
 *
 * Sama logiikka on verkkokäyttöliittymässä ja mittausasemassa.
 */
object EvaporatorSizing {

    /** Raja-arvo ilmahöyrystimen suurelle lähestymislämpötilalle (K). */
    const val HIGH_APPROACH_K = 12.0

    /** Imutulistuksen raja (K): sen alapuolella lämpö ei siirry ilmapuolelta kylmäaineelle. */
    const val LOW_SUPERHEAT_K = 3.5

    /** Normaalin imutulistuksen raja kylmiökoneikossa (K). */
    const val MAX_SUPERHEAT_K = 12.0

    /**
     * Normaalin imutulistuksen raja pakastekoneikossa (K).
     *
     * Pakastekoneikossa imu- ja nestelinja jäätyvät ja lämenevät, joten
     * konehuoneesta mitattu 20–30 K on siellä normaali tilanne.
     */
    const val FREEZER_MAX_SUPERHEAT_K = 30.0

    /**
     * Alimitoitettu höyrystin -diagnoosin tulos.
     *
     * @param state vian laatu: undersized, weak_transfer, undercharge tai blocked
     * @param title otsikko
     * @param explanation selitys
     * @param reference viitearvo
     * @param action korjausehdotus
     */
    data class Diagnosis(
        val state: String,
        val title: String,
        val explanation: String,
        val reference: String,
        val action: String,
    )

    /**
     * Tunnistaa alimitoitetun höyrystimen tai ilmapuolen häiriön.
     *
     * @param airOutC ilman lähtölämpötila höyrystimen jälkeen (°C)
     * @param evapSatC kylmäaineen höyrystymislämpötila (°C)
     * @param superheatK imutulistus (K)
     * @param subcoolingK alijäähdytys (K)
     * @param isFreezer onko kohde pakastin
     * @param frostedLines onko imu- ja nestelinja jäätynyt
     * @return havainto tai null, kun lähestymislämpö on normaali
     */
    fun evaluate(
        airOutC: Double?,
        evapSatC: Double?,
        superheatK: Double?,
        subcoolingK: Double?,
        isFreezer: Boolean = false,
        frostedLines: Boolean = false,
    ): Diagnosis? {
        if (airOutC == null || evapSatC == null || superheatK == null) return null
        if (!airOutC.isFinite() || !evapSatC.isFinite() || !superheatK.isFinite()) return null

        val approachK = airOutC - evapSatC
        if (approachK < HIGH_APPROACH_K) return null

        val shownApproach = deltaText(roundedDelta(approachK))
        val shownSh = deltaText(roundedDelta(superheatK))
        val maxNormalSh = if (isFreezer) FREEZER_MAX_SUPERHEAT_K else MAX_SUPERHEAT_K
        // Jäätyvissä putkistoissa konehuoneen mittaus ei ole höyrystimen oma mittaus.
        val frostNote = if (frostedLines) {
            " Kylmähuoneen putkisto jäätyy, joten konehuoneesta mitattu imutulistus ei " +
                "välttämättä ole höyrystimen oma imutulistus."
        } else {
            ""
        }
        val freezerNote = if (isFreezer) {
            " Pakastekoneikossa konehuoneesta mitattu imutulistus voi olla 20–30 K, " +
                "joten sitä ei sekoiteta kylmäainevajaukseen."
        } else {
            ""
        }

        // 1. Suuri lähestymislämpö ja matala imutulistus: lämmönsiirto heikentynyt.
        if (superheatK < LOW_SUPERHEAT_K) {
            return Diagnosis(
                state = "weak_transfer",
                title = "Höyrystimen lämmönsiirto on heikentynyt (jäinen kenno tai puhallinvika)",
                explanation = "Ilman ja höyrystymislämpötilan ero on suuri ($shownApproach K), " +
                    "ja imutulistus on jäänyt matalaksi ($shownSh K). Lämpö ei siirry ilmasta " +
                    "kylmäaineeseen: tarkista höyrystimen huurtuminen, sulatuksen toiminta ja " +
                    "puhaltimet." + frostNote,
                reference = "Viitearvot: ilmahöyrystimen lähestymislämpö on normaalisti 6–10 K ja " +
                    "imutulistus 4–12 K. Yli 12 K lähestymislämpö yhdessä alle 3,5 K imutulistuksen " +
                    "kanssa tarkoittaa, ettei lämpö siirry ilmapuolelta kylmäaineelle.",
                action = "Korjaus: toiminnallinen vika – tarkista kennojen sulatus, puhaltimet ja " +
                    "ilmanvaihto sekä ilman lämpötilan mittauspaikka.",
            )
        }

        // 2. Suuri lähestymislämpö ja suuri imutulistus: kylmäainevajaus tai tukos.
        if (superheatK > maxNormalSh) {
            val lowSubcooling = subcoolingK != null && subcoolingK < 2.0
            return Diagnosis(
                state = if (lowSubcooling) "undercharge" else "blocked",
                title = if (lowSubcooling) {
                    "Höyrystin käy vajaena (viittaa kylmäainevajaukseen)"
                } else {
                    "Höyrystin käy vajaena (viittaa paisuntaventtiilin tai kuivaimen tukokseen)"
                },
                explanation = "Ilman ja höyrystymislämpötilan ero on suuri ($shownApproach K) " +
                    "ja imutulistus on korkea ($shownSh K). Höyrystimen pinta-ala ei ole kokonaan " +
                    "käytössä liian pienen kylmäainesyötön vuoksi." + frostNote + freezerNote,
                reference = "Viitearvot: imutulistus 4–12 K ja alijäähdytys 3–7 K. Pieni alijäähdytys " +
                    "yhdessä suuren imutulistuksen kanssa on kylmäainevajauden kuva; normaali " +
                    "alijäähdytys yhdessä suuren imutulistuksen kanssa viittaa paisuntaventtiilin " +
                    "tai kuivaimen tukokseen.",
                action = if (lowSubcooling) {
                    "Korjaus: toiminnallinen vika – tee vuotoselvittely ennen täyttöä. Täyttö ja " +
                        "tyhjennys vain valmistajan ohjeen mukaan: täyttöpaino, täyttömenetelmä ja " +
                        "kylmäaineen määrä ovat laitekohtaisia."
                } else {
                    "Korjaus: toiminnallinen vika – tarkista paisuntaventtiili, kuivain ja suodatin " +
                        "sekä kylmäaineen määrä."
                },
            )
        }

        // 3. Suuri lähestymislämpö ja normaali imutulistus: mitoitusvirhe.
        return Diagnosis(
            state = "undersized",
            title = "Höyrystin on alimitoitettu suhteessa kompressoriin",
            explanation = "Ilman ja höyrystymislämpötilan ero on poikkeuksellisen suuri " +
                "($shownApproach K), vaikka imutulistus ($shownSh K) pysyy normaalilla " +
                "säätöalueella. Paisuntaventtiili syöttää kylmäainetta oikein, mutta " +
                "höyrystimen lämmönsiirtopinta-ala on liian pieni kompressorin pumppaustehoon " +
                "nähden, mikä pakottaa imupaineen liian alas." + frostNote,
            reference = "Viitearvot: ilmahöyrystimen lähestymislämpö on normaalisti 6–10 K. " +
                "Yli 12 K tarkoittaa, ettei höyrystin jaksa jäähdyttää ilmaa kompressorin " +
                "pumppaustehon vaatimalla tasolla.",
            action = "Korjaus: mitoitusvirhe – tarkista höyrystimen valinta ja pinta-ala suhteessa " +
                "kompressorin kapasiteettiin. Vika ei korjaudu säätöllä, vaan vaatii oikean " +
                "kokoisen höyrystimen tai pienemmän kompressorin.",
        )
    }

    /**
     * Pyöristetty lämpötilaero, jota käytetään suhteiden laskennassa.
     *
     * @param deltaK lämpötilaero (K)
     */
    private fun roundedDelta(deltaK: Double): Double {
        val magnitude = abs(deltaK)
        return if (magnitude < 1.0) {
            Math.floor(magnitude * 100.0 + 0.5) / 100.0
        } else {
            Math.floor(magnitude * 10.0 + 0.5) / 10.0
        }
    }

    /**
     * Muotoilee lämpötilaeron suomalaisella desimaalipilkulla.
     *
     * @param magnitude lämpötilaero (K)
     */
    private fun deltaText(magnitude: Double): String =
        if (magnitude < 1.0) {
            String.format(Locale("fi", "FI"), "%.2f", magnitude)
        } else {
            String.format(Locale("fi", "FI"), "%.1f", magnitude)
        }
}
