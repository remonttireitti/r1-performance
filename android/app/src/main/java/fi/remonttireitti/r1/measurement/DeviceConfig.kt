package fi.remonttireitti.r1.measurement

/**
 * R1-laitteen tyyppi.
 *
 * R1 on lämpö- ja jäähdytyskone. Tyyppi määrää mitä lämpötiloja ja
 * paineita mittausjärjestelyssä odotetaan:
 *
 *  - Ilma-vesi: ulkoilma vaihtuu vedeksi lämpötilan (tai jäähdytyksen)
 *    vaihdossa. Ulkoilman lämpötila mitataan tuloilmasta.
 *  - Vesi-vesi: sekä lämmitys- että jäähdytyspuoli ovat vettä. Kaksi
 *    erillistä vesikierron lämpötilaa mitataan.
 *
 * Molemmissa tapauksissa kylmäpiirin mittaus (imukaasu, paineistuma,
 * nestelinja) tehdään samalla tavalla, joten vaikutus on lähinnä
 * siinä, mitä lisäantureita vaaditaan ja mitä raporttiin kirjoitetaan.
 */
enum class DeviceType(val label: String) {
    AirToWater("Ilma-vesi"),
    WaterToWater("Vesi-vesi"),
    ;

    companion object {
        fun fromName(value: String?): DeviceType =
            entries.firstOrNull { it.name == value } ?: AirToWater
    }
}

/**
 * Kompressorin sähkösyöttö.
 *
 *  - SinglePhase: kompressori on kytketty yhteen vaiheeseen. Mittasalkussa
 *    on yksi PZEM-moduuli.
 *  - ThreePhase: kompressori on kytketty kolmeen vaiheeseen. Mittasalkussa
 *    on kolme PZEM-moduulia ja tehot summataan.
 *
 * Vaikuttaa siihen, miten mittasalkun kokonaispätöteho muodostetaan ja
 * miten se raportoidaan.
 *
 * Valinta tehdään verkkokäyttöliittymässä ja se luetaan mittausprojekista,
 * joten kaikki sovellukset käyttävät samaa vaihetta.
 */
enum class SupplyPhase(val label: String) {
    SinglePhase("1 vaihe"),
    ThreePhase("3 vaihe"),
    ;

    /** Tarvitseeko tila kolmea PZEM-moduulia? */
    val usesThreeMeters: Boolean get() = this == ThreePhase

    /**
     * Mittausmenetelmän kuvaus.
     *
     * Menetelmä riippuu vaiheesta ja mittarista: kolmevaiheisessa
     * Teston pihtiamperimittarissa mitataan vain yksi vaihe ja oletetaan
     * vaiheiden tasapaino.
     */
    fun methodLabel(meter: ElectricalSource): String = when {
        meter == ElectricalSource.Testo && usesThreeMeters ->
            "3 vaihe · Testo mittaa yhden vaiheen, vaiheet oletetaan tasapainoisiksi"
        meter == ElectricalSource.Testo -> "1 vaihe · Teston mitattu vaihe on koko koneen teho"
        meter == ElectricalSource.Shelly && usesThreeMeters ->
            "3 vaihe · Shelly mittaa kaikki kolme vaihetta erikseen"
        meter == ElectricalSource.Shelly -> "1 vaihe · Shellyn vaiheen C/L3 teho"
        meter == ElectricalSource.Manual -> "1 vaihe · teho syötetään käsin"
        meter == ElectricalSource.AirflowEstimate -> "teho arvioidaan ilmanvirtauksesta"
        usesThreeMeters -> "3 vaihe · ESP32-mittasalkun vaiheiden tehot summataan"
        else -> "1 vaihe · ESP32-mittasalkun vaiheen 1 teho"
    }

    companion object {
        fun fromName(value: String?): SupplyPhase =
            entries.firstOrNull { it.name == value } ?: ThreePhase

        /**
         * Palauttaa vaiheen projektin arvosta.
         *
         * Verkkokäyttöliittymä kirjoittää `single_phase` tai `three_phase`.
         * Tuntematon arvo tulkitaan kolmivaiheiseksi, jotta mittaus ei jää
         * arvailun varaan.
         */
        fun fromProjectCode(value: String?): SupplyPhase = when (value) {
            "single_phase", "1", "single" -> SinglePhase
            "three_phase", "3", "three" -> ThreePhase
            else -> ThreePhase
        }
    }
}
