package fi.remonttireitti.r1.measurement

/**
 * Sähkötehon lähde.
 *
 * 1-vaiheisen laitteen sähköteho mitataan ESP32-mittasalkusta yhdellä
 * vaiheella, mutta lämpötehon voi määrittää myös ilman sähkömittaria:
 * pihtimittarilla mitatusta ilmanvirtauksesta ja lämpötilaerosta saadaan
 * lämpöteho, josta sähköteho voidaan arvioida vertailu-COP:n avulla.
 */
enum class ElectricalSource(val label: String) {
    /** ESP32-mittasalkku (PZEM-004T). */
    Esp32("ESP32-mittasalkku"),

    /**
     * Shelly EM3 / Pro 3EM -mittari.
     *
     * Mittari luetaan suoraan lähiverkosta, joten tabletti ei tarvitse
     * pilvipalvelua lukemiseen. Se mittaa kaikki kolme vaihetta erikseen.
     */
    Shelly("Shelly EM3 / Pro 3EM"),

    /** Testo Smart -anturin tehokanava. */
    Testo("Teston tehokanava"),

    /** Käyttäjän syöttämä käsilukema. */
    Manual("Käsilukema"),

    /** Arvio ilmanvirtauksesta ja vertailu-COP:sta. */
    AirflowEstimate("Arvio: ilmanvirtaus + COP-oletus"),
    ;

    /**
     * Mittaaiko avaimet, jotka tallennetaan mittausprojektiin.
     *
     * Arvo on sama kuin verkkokäyttöliittymässä ja mittausasemassa, joten
     * kaikki sovellukset näyttävät saman mittarin.
     */
    val projectCode: String
        get() = when (this) {
            Esp32 -> "esp32"
            Shelly -> "shelly_pro_3em"
            Testo -> "testo"
            Manual -> "manual"
            AirflowEstimate -> ""
        }

    /**
     * Onko lähde sellainen mittari, joka mittaa kaikki kolme vaihetta erikseen.
     *
     * Vaihekohtaiset lukemat lähetetään vain tällaisista lähteistä, koska
     * Teston pihtiamperimittari näkee vain yhden vaiheen.
     */
    val measuresPhases: Boolean
        get() = this == Esp32 || this == Shelly

    companion object {
        /** Palauttaa lähteen nimen perusteella. */
        fun fromName(value: String?): ElectricalSource =
            entries.firstOrNull { it.name == value } ?: Esp32

        /**
         * Palauttaa lähteen projektikoodin perusteella.
         *
         * Tuntematon arvo tulkitaan ESP32-mittasalkuksi, jotta vanha
         * tallennus ei jää lukittuksi mihinkään.
         */
        fun fromProjectCode(value: String?): ElectricalSource = when (value) {
            "esp32" -> Esp32
            "shelly_pro_3em" -> Shelly
            "testo" -> Testo
            "manual" -> Manual
            else -> Esp32
        }
    }
}
