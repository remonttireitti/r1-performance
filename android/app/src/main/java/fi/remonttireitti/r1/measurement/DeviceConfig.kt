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
 */
enum class SupplyPhase(val label: String) {
    SinglePhase("1 vaihe"),
    ThreePhase("3 vaihe"),
    ;

    /** Tarvitseeko tila kolmea PZEM-moduulia? */
    val usesThreeMeters: Boolean get() = this == ThreePhase

    companion object {
        fun fromName(value: String?): SupplyPhase =
            entries.firstOrNull { it.name == value } ?: ThreePhase
    }
}
