package fi.remonttireitti.r1.report

import kotlinx.serialization.Serializable

/**
 * Palveluraportin tyyppi.
 *
 *  - **Tyhjennys**: tyhjiöajo imu-pumpulla, mitataan absoluuttipaineen
 *    laskenta kohti nollaa ja pidetään tyhjiötasoa yllä.
 *  - **Tiiveyskoe**: piilotus typellä, seurataan paineen pudotusta.
 */
@Serializable
enum class ReportKind(val label: String) {
    /** Tyhjennysraportti (alipainemittari). */
    Evacuation("Tyhjennys"),

    /** Tiiveyskoe (pressure leak test). */
    LeakTest("Tiiveyskoe"),
    ;

    companion object {
        /** Palauttaa tyypin nimen perusteella. */
        fun fromName(value: String?): ReportKind =
            entries.firstOrNull { it.name == value } ?: Evacuation
    }
}

/** Raportin hyväksymisestä. */
@Serializable
enum class Verdict(val label: String) {
    /** Vaatimukset täyttyivät. */
    Pass("HYVÄKSYTTY"),

    /** Vaatimukset eivät täyttyneet. */
    Fail("HYVÄKSYTTY EI"),

    /** Mittaus oli liian lyhyt tai epätäydellinen. */
    Incomplete("EI VOITU ARVIOIDA"),
}

/** Yksi mittauspiste (aika, paine, lämpötila). */
@Serializable
data class ReportPoint(
    /** Aika millisekunteina epochista. */
    val tMillis: Long,
    /** Paine baareina gauge (suhteellinen ilmanpaineeseen). */
    val pressureBarG: Double? = null,
    /** Paine baareina absoluuttina. */
    val pressureBarAbs: Double? = null,
    /** Lämpötila (°C), jos mitattiin. */
    val temperatureC: Double? = null,
)

/** Mittauksen asetukset ja rajat. */
@Serializable
data class ReportConfig(
    /** Tyhjennyksen tavoiteabsoluuttipaine (mbar). */
    val targetVacuumMbar: Double = 1.0,
    /** Tyhjennystason pidätysaika (s). */
    val holdSeconds: Int = 60,
    /** Tiiveyskoe: sallittu paineen pudotus (bar/tunti). */
    val maxDropBarPerHour: Double = 0.5,
    /** Tiiveyskoe: vähimmäiskesto (s), jotta tulos on luotettava. */
    val minDurationSeconds: Int = 300,
    /** Ilmanpaine (bar), jota käytetään gauge → absoluutti -muunnoksessa. */
    val atmosphereBar: Double = 1.01325,
    /** Asiakas. */
    val customer: String? = null,
    /** Laite tai kohte. */
    val device: String? = null,
    /** Vapaa muistiinpanot. */
    val notes: String? = null,
)

/** Yksi mittaustulos luku numeroina. */
@Serializable
data class Metric(
    val label: String,
    val value: Double,
    val unit: String,
)

/** Raportin tulos. */
@Serializable
data class ReportResult(
    val verdict: Verdict,
    val summary: String,
    val metrics: List<Metric> = emptyList(),
    val notes: List<String> = emptyList(),
)

/**
 * Tallennettu palveluraportti.
 *
 * Raportit tallennetaan laitteelle ja ne voidaan jakaa PDF-muodossa.
 */
@Serializable
data class ServiceReport(
    /** Raportin yksilöivä tunnus. */
    val id: String,
    /** Raportin tyyppi. */
    val kind: ReportKind,
    /** Raportin otsikko. */
    val title: String,
    /** Asiakas. */
    val customer: String? = null,
    /** Laite tai kohde. */
    val device: String? = null,
    /** Mittauksen aloitusaika (epoch-ms). */
    val startedAtMillis: Long,
    /** Mittauksen kesto (ms). */
    val durationMillis: Long,
    /** Käytetyt rajat ja tiedot. */
    val config: ReportConfig,
    /** Mittauspisteet. */
    val points: List<ReportPoint>,
    /** Tulos. */
    val result: ReportResult,
) {
    /** Raportin yksilöivä tunnus lyhyesti. */
    val shortId: String get() = id.takeLast(8)
}
