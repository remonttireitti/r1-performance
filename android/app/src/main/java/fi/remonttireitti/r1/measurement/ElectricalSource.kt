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

    /** Testo Smart -anturin tehokanava. */
    Testo("Teston tehokanava"),

    /** Käyttäjän syöttämä käsilukema. */
    Manual("Käsilukema"),

    /** Arvio ilmanvirtauksesta ja vertailu-COP:sta. */
    AirflowEstimate("Arvio: ilmanvirtaus + COP-oletus"),
    ;

    companion object {
        /** Palauttaa lähteen nimen perusteella. */
        fun fromName(value: String?): ElectricalSource =
            entries.firstOrNull { it.name == value } ?: Esp32
    }
}
