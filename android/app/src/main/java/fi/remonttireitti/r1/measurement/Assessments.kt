package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.RefrigerantProperties
import java.util.Locale
import kotlin.math.abs

/**
 * Arvon tarkkuusaste.
 *
 * Sama jaottelu kuin R1 Mittari PC -sovelluksessa.
 */
enum class AssessmentLevel {
    /** Vertailuarvo (ei hälytystä). */
    Reference,

    /** Tieto (esimerkiksi käsinarvojen käyttö). */
    Note,

    /** Rajoitus (mittaus ei riitä arvioon). */
    Limitation,

    /** Huomio (arvo poikkeaa vertailusta). */
    Warning,
}

/**
 * Yksi arvio tai diagnoosivihje.
 *
 * @param level tarkkuusaste
 * @param title otsikko
 * @param explanation selitys
 */
data class Assessment(
    val level: AssessmentLevel,
    val title: String,
    val explanation: String,
    /**
     * Ongelman luonne: mittausongelma, toiminnallinen vika tai tyhjä.
     *
     * Mittausongelma korjataan mittauksella, toiminnallinen vika laitteella
     * tai asennuksella.
     */
    val kind: String? = null,
    /** Viitearvo: mitä mitattujen arvojen pitäisi olla. */
    val reference: String? = null,
    /** Korjausehdotus: mitä on tehtävä, jotta ongelma poistuu. */
    val action: String? = null,
) {
    /** Tason näyttönimi. */
    val severity: String
        get() = when (level) {
            AssessmentLevel.Warning -> "HUOMIO"
            AssessmentLevel.Limitation -> "RAJAUS"
            AssessmentLevel.Note -> "TIETO"
            AssessmentLevel.Reference -> "VERTAILU"
        }

    /** Ongelman luonne näyttönimenä. */
    val problemKind: String
        get() = when (kind) {
            "measurement" -> "MITTAUSONGELMA"
            "functional" -> "TOIMINNALLINEN VIKA"
            else -> ""
        }

    /** Korostusväri (sama kuin PC-sovelluksessa). */
    val accent: String
        get() = when (level) {
            AssessmentLevel.Warning -> "#D3A176"
            AssessmentLevel.Limitation -> "#92A4B1"
            AssessmentLevel.Note -> "#94BEB3"
            AssessmentLevel.Reference -> "#7CA99C"
        }
}

/**
 * Arvioinnin lähtöarvot.
 *
 * @param fluid kylmäaine
 * @param expansion paisuntaventtiilin tyyppi ("txv" tai "eev")
 * @param electricalEnabled onko sähkömittaus käytössä
 * @param manualRoleCount käsinarvojen määrä analyysissä
 * @param compressorKnown onko kompressorin tiedot tiedossa
 * @param lowPressureBarG matalapaine (bar(g))
 * @param highPressureBarG korkeapaine (bar(g))
 * @param suctionTempC imukaasun lämpötila (C)
 * @param dischargeTempC kuumakaasun lämpötila (C)
 * @param liquidTempC nestelinjan lämpötila (C)
 * @param evapSaturationC höyrystyminen (C)
 * @param condSaturationC lauhtuminen (C)
 * @param superheatK tulistus (K)
 * @param subcoolingK alijäähdytys (K)
 * @param cop laskettu COP
 * @param electricalPowerW sähköteho (W)
 * @param analysis mittauksen luotettavuuden analyysit (lähestymislämpötila,
 *   energiatasapaino, kylmäaineen vajaus ja ylitäyttö)
 */
data class AssessmentInput(
    val fluid: String = "R410A",
    val expansion: String = "txv",
    val electricalEnabled: Boolean = true,
    val manualRoleCount: Int = 0,
    val compressorKnown: Boolean = false,
    val lowPressureBarG: Double? = null,
    val highPressureBarG: Double? = null,
    val suctionTempC: Double? = null,
    val dischargeTempC: Double? = null,
    val liquidTempC: Double? = null,
    val evapSaturationC: Double? = null,
    val condSaturationC: Double? = null,
    /** Höyrystimen väliaineen nimi (keruuliuos, vesi, ilma). */
    val evapMedium: String = "väliaine",
    /**
     * Höyrystimenpuolen tallennusarvo (water, glycol, brine, air, direct).
     *
     * "direct" tarkoittaa suoraa kylmäaine–ilma-höyrystintä eli kylmiö- ja
     * pakastinkoneikon ilmahöyrystintä. Silloin ilman ja höyrystymislämpötilan
     * ero kertoo lämmönsiirron tehokkuudesta.
     */
    val evapSideType: String = "",
    /** Projektin laitetyyppi (esimerkiksi cold_room, freezer). */
    val equipmentType: String = "",
    /** Lauhduttimen väliaineen nimi. */
    val condMedium: String = "väliaine",
    /** Höyrystimestä poistuva mitattu lämpötila (°C). */
    val evapOutC: Double? = null,
    /** Lauhduttimesta poistuva mitattu lämpötila (°C). */
    val condOutC: Double? = null,
    val superheatK: Double? = null,
    val subcoolingK: Double? = null,
    val cop: Double? = null,
    val electricalPowerW: Double? = null,
    val analysis: PerformanceAnalysis.Result = PerformanceAnalysis.Result(),
)

/**
 * Arvio- ja diagnoosilogiikka.
 *
 * Sama logiikka kuin R1 Mittari PC -sovelluksessa: seulontasääntöjä, ei
 * valmistajan säätö- tai täyttöohjetta eikä viallisen osan diagnoosia.
 */
object AssessmentEngine {

    /** Ilmakehän paine (bar). */
    private const val ATMOSPHERE = 1.01325

    /**
     * Muodostaa arviot mittauksen perusteella.
     *
     * @param input arvioinnin lähtöarvot
     * @param properties kylmäaineen termodynamiikka
     * @return enintään kuusi arviota, vakavin ensin
     */
    fun evaluate(input: AssessmentInput, properties: RefrigerantProperties): List<Assessment> {
        val result = mutableListOf<Assessment>()

        val required = listOf(
            "p_low_barg" to "imupaine",
            "p_high_barg" to "korkeapaine",
            "t_suction_c" to "imukaasu",
            "t_discharge_c" to "kuumakaasu",
            "t_liquid_c" to "nestelinja",
        )
        val missing = required
            .filter { (key, _) ->
                when (key) {
                    "p_low_barg" -> input.lowPressureBarG == null
                    "p_high_barg" -> input.highPressureBarG == null
                    "t_suction_c" -> input.suctionTempC == null
                    "t_discharge_c" -> input.dischargeTempC == null
                    else -> input.liquidTempC == null
                }
            }
            .map { it.second }

        if (missing.isNotEmpty()) {
            result.add(
                Assessment(
                    AssessmentLevel.Limitation,
                    "Arvio on osittainen",
                    "Puuttuu: " + missing.joinToString(", ") +
                        ". Puuttuvaa lukemaa ei korvata nollalla eikä sen perusteella " +
                        "tehdä vikapäätelmää.",
                ),
            )
        }

        if ((input.lowPressureBarG != null && input.evapSaturationC == null) ||
            (input.highPressureBarG != null && input.condSaturationC == null)
        ) {
            result.add(
                Assessment(
                    AssessmentLevel.Warning,
                    "Kyllästyslämpö ei voida laskea",
                    "Paine on kylmäaineen taulukkoalueen ulkopuolella tai kylmäaine puuttuu. " +
                        "Tarkista valinta ja bar(g)/bar(a); arvoa ei ekstrapoloida.",
                ),
            )
        }

        // Lähestymislämpötilat: pieni lämpötilaero kylläislämpötilaan tarkoittaa,
        // ettei mitattua lämpötilaa voi pitää luotettavana. Kumpikin lämmönvaihtimi
        // nimetään omalla nimellään ja väliaine mainitaan, jottei havainto jää
        // geneeriseksi: sama teksti löytyy verkkokäyttöliittymästä.
        val approach = input.analysis.approach
        if (approach.evaporatorTooSmall) {
            val reference = input.evapSaturationC?.let { sat ->
                "Viitearvot: lähestymislämpö vähintään 3 K, eli höyrystimen lähtölämpötila " +
                    "vähintään ${tempText(sat + 3.0)} °C (mitattu " +
                    "${input.evapOutC?.let { tempText(it) } ?: "—"} °C)."
            } ?: ""
            result.add(
                withAdvice(
                    title = "Höyrystimen lähestymislämpö on pieni",
                    explanation = approachWarning(
                        approach.evaporatorK!!,
                        "höyrystimen",
                        input.evapMedium,
                        input.evapOutC,
                        input.evapSaturationC,
                        "höyrystymislämpö",
                    ),
                    kind = "measurement",
                    reference = reference,
                    action = approachAction(),
                ),
            )
        }
        if (approach.condenserTooSmall) {
            val reference = input.condSaturationC?.let { sat ->
                "Viitearvot: lähestymislämpö vähintään 3 K, eli lauhduttimen lähtölämpötila " +
                    "enintään ${tempText(sat - 3.0)} °C (mitattu " +
                    "${input.condOutC?.let { tempText(it) } ?: "—"} °C)."
            } ?: ""
            result.add(
                withAdvice(
                    title = "Lauhduttimen lähestymislämpö on pieni",
                    explanation = approachWarning(
                        approach.condenserK!!,
                        "lauhduttimen",
                        input.condMedium,
                        input.condOutC,
                        input.condSaturationC,
                        "lauhdumislämpö",
                    ),
                    kind = "measurement",
                    reference = reference,
                    action = approachAction(),
                ),
            )
        }

        // Liuospuolen lämpötilaerot: lämpöteho lasketaan näistä, joten pieni
        // lämpötilaero tekee lämpötehosta herkän yhden asteen mittausvirheelle.
        val fluidDelta = input.analysis.fluidDelta
        if (fluidDelta.evaporatorTooSmall) {
            result.add(
                withAdvice(
                    title = "Höyrystimen lämpötilaero on pieni",
                    explanation = fluidDeltaWarning(
                        fluidDelta.evaporatorK!!,
                        "höyrystimen",
                        input.evapMedium,
                    ),
                    kind = "measurement",
                    reference = "Viitearvot: lämpötilaero vähintään 3 K (mitattu " +
                        "${tempText(abs(fluidDelta.evaporatorK!!))} K).",
                    action = fluidDeltaAction(),
                ),
            )
        }
        if (fluidDelta.condenserTooSmall) {
            result.add(
                withAdvice(
                    title = "Lauhduttimen lämpötilaero on pieni",
                    explanation = fluidDeltaWarning(
                        fluidDelta.condenserK!!,
                        "lauhduttimen",
                        input.condMedium,
                    ),
                    kind = "measurement",
                    reference = "Viitearvot: lämpötilaero vähintään 3 K (mitattu " +
                        "${tempText(abs(fluidDelta.condenserK!!))} K).",
                    action = fluidDeltaAction(),
                ),
            )
        }

        // Energiatasapainon ristiintarkistus: kylmäainepuolen ja liuospuolen
        // lämpötehojen erotus.
        val balance = input.analysis.balance
        val deviation = balance.deviationPct
        val refrigerantKw = balance.refrigerantKw
        val fluidKw = balance.fluidKw
        if (deviation != null && refrigerantKw != null && fluidKw != null) {
            if (deviation > PerformanceAnalysis.BALANCE_WARNING_PCT) {
                result.add(
                    Assessment(
                        AssessmentLevel.Warning,
                        "Energiatasapaino ei täsmää",
                        "Energiatasapaino ei täsmää: kylmäainepuolen ja liuospuolen lämpötehot " +
                            "eroavat ${f(deviation)} % (kylmäaine ${f2(refrigerantKw)} kW, " +
                            "liuos ${f2(fluidKw)} kW). Tarkista käsin syötetty virtaama, " +
                            "liuosen tiheys ja lämmökapasiteetti sekä antureiden sijoitus.",
                    ),
                )
            } else if (deviation >= PerformanceAnalysis.BALANCE_NOTE_PCT) {
                result.add(
                    Assessment(
                        AssessmentLevel.Note,
                        "Energiatasapainon poikkeama",
                        "Energiatasapainon poikkeama on ${f(deviation)} % (kylmäaine " +
                            "${f2(refrigerantKw)} kW, liuos ${f2(fluidKw)} kW). " +
                            "Pieni virtaama- tai anturivirhe selittää osan siitä.",
                    ),
                )
            }
        } else if (balance.heatingMode && balance.skippedReason != null) {
            result.add(
                Assessment(
                    AssessmentLevel.Limitation,
                    "Energiatasapainon tarkistus ei ole käytettävissä",
                    balance.skippedReason,
                ),
            )
        }

        // Kylmäaineen vajaus ja ylitäyttö.
        val charge = input.analysis.charge
        if (charge.undercharged) {
            result.add(
                Assessment(
                    AssessmentLevel.Warning,
                    "Kylmäainetta on liian vähän",
                    "Suuri tulistus ja pieni alijäähdytys: kylmäainetta on liian vähän. " +
                        "Tarkista kylmäainemäärä ja vuoto.",
                ),
            )
        }
        if (charge.overcharged) {
            result.add(
                Assessment(
                    AssessmentLevel.Warning,
                    "Kylmäainetta on liikaa",
                    "Suuri alijäähdytys ja pieni tulistus: kylmäainetta on liikaa. " +
                        "Tarkista kylmäainemäärä.",
                ),
            )
        }

        // Alimitoitettu höyrystin kylmiö- ja pakastinkoneikossa: ilmahöyrystimellä
        // ilman ja höyrystymislämpötilan ero kertoo lämmönsiirron tehokkuudesta.
        // Split-laitteilla (ILP) on oma ilmapuolen diagnostiikka, jota tämä ei korvaa.
        if (input.evapSideType == "direct") {
            val sizing = EvaporatorSizing.evaluate(
                airOutC = input.evapOutC,
                evapSatC = input.evapSaturationC,
                superheatK = input.superheatK,
                subcoolingK = input.subcoolingK,
                isFreezer = input.equipmentType == "freezer",
                frostedLines = input.equipmentType == "cold_room" || input.equipmentType == "freezer",
            )
            if (sizing != null) {
                result.add(
                    withAdvice(
                        title = sizing.title,
                        explanation = sizing.explanation,
                        kind = "functional",
                        reference = sizing.reference,
                        action = sizing.action,
                    ),
                )
            }
        }

        if (input.manualRoleCount > 0) {
            result.add(
                Assessment(
                    AssessmentLevel.Note,
                    "Analyysissä ${input.manualRoleCount} käsinarvoa",
                    "Käsinarvot täydentävät vain puuttuvia anturiarvoja. Ne ovat tämän " +
                        "käynnistyskerran analyysiarvoja, eivät todiste anturiyhteydestä eikä " +
                        "niitä lähetetä anturidatana.",
                ),
            )
        }

        input.superheatK?.let { superheat ->
            val eev = input.expansion == "eev"
            val low = if (eev) 2.0 else 4.0
            val high = if (eev) 8.0 else 12.0
            val outside = superheat < low || superheat > high
            val explanation = if (superheat < 0) {
                "Negatiivinen laskennallinen tulistus: tarkista kylmäaine, paine ja " +
                    "anturin mittauspaikka. Lukema ei yksin osoita venttiilivikaa."
            } else {
                "Yleinen vertailu ${f(low)}–${f(high)} K, ei säätöohje. " +
                    if (outside) {
                        "Arvo poikkeaa vertailusta: tarkista kuorma, anturipaikat ja " +
                            "valmistajan tavoite."
                    } else {
                        "Arvo on vertailualueella; varmista silti valmistajan tavoite ja " +
                            "käyttötila."
                    }
            }
            result.add(
                Assessment(
                    if (outside) AssessmentLevel.Warning else AssessmentLevel.Reference,
                    "Tulistus ${f(superheat)} K · ${if (eev) "EEV" else "TXV"}",
                    explanation,
                ),
            )
        }

        input.subcoolingK?.let { subcooling ->
            val outside = subcooling < 3 || subcooling > 10
            val explanation = if (subcooling < 0) {
                "Negatiivinen alijäähdytys: tarkista nestelinjan mittauspaikka, " +
                    "kylmäaine ja paine. Tulos ei yksin osoita kylmäainevajetta."
            } else {
                "Yleinen tarkistusalue 3–10 K, ei täyttöohje. " +
                    if (outside) {
                        "Vertaa valmistajan tavoitearvoon ja käyttöolosuhteisiin."
                    } else {
                        "Arvo on vertailualueella; tämä ei yksin varmista oikeaa " +
                            "kylmäainetäyttöä."
                    }
            }
            result.add(
                Assessment(
                    if (outside) AssessmentLevel.Warning else AssessmentLevel.Reference,
                    "Alijäähdytys ${f(subcooling)} K",
                    explanation,
                ),
            )
        }

        val low = input.lowPressureBarG
        val high = input.highPressureBarG
        if (low != null && high != null && low + ATMOSPHERE > 0) {
            val ratio = (high + ATMOSPHERE) / (low + ATMOSPHERE)
            val range = ratioRange(input.fluid, properties)
            val outside = ratio < 1.15 ||
                (range != null && (ratio < range.first * 0.8 || ratio > range.second * 1.15))
            val explanation = if (ratio < 1.15) {
                "Paine-ero on pieni: kompressori voi olla pysähtynyt tai järjestelmä " +
                    "tasaantumassa. Tarkista käyntitila ennen vian arviointia."
            } else if (range != null) {
                "${input.fluid}:n suuntaa-antava vertailu ${f(range.first)}–${f(range.second)} " +
                    "(höyrystyminen 0–7 °C, lauhtuminen 35–55 °C). Käyttötila ja kuorma " +
                    "vaikuttavat."
            } else {
                "Painesuhde käyttää absoluuttipaineita. Kylmäaineelle ei ole tämän " +
                    "käyttöalueen vertailua."
            }
            result.add(
                Assessment(
                    if (outside) AssessmentLevel.Warning else AssessmentLevel.Reference,
                    "Painesuhde ${f(ratio)}",
                    explanation,
                ),
            )
        }

        if (input.electricalEnabled && input.cop == null) {
            val reason = when {
                input.electricalPowerW == null || input.electricalPowerW <= 50 ->
                    "Sähköteho puuttuu tai kuorma on liian pieni luotettavaan COP-arvioon."
                !input.compressorKnown ->
                    "Projektin kompressori- ja suoritusarvot puuttuvat."
                else ->
                    "Lämpötehon laskentaan tarvittavat mittaukset tai kompressorin " +
                        "suoritusarvot puuttuvat."
            }
            result.add(
                Assessment(
                    AssessmentLevel.Limitation,
                    "COP ei ole arvioitavissa",
                    reason + " Puuttuva COP ei tarkoita nollahyötysuhdetta.",
                ),
            )
        }

        if (result.isEmpty()) {
            result.add(
                Assessment(
                    AssessmentLevel.Limitation,
                    "Ei riittävästi vertailutietoja",
                    "Tarkista mittauspisteet, projektin kylmäaine ja laitteen käyttötila.",
                ),
            )
        }

        return result.sortedByDescending { it.level.ordinal }.take(6)
    }

    /**
     * Muodostaa havainnon, jossa on luonne, viitearvo ja korjausehdotus.
     *
     * Viitearvo ja korjausehdotus kulkevat myös selityksen tekstissä, jotta
     * sama havainto toimii kaikilla alustoilla ilman erillistä renderöintiä.
     *
     * @param title otsikko
     * @param explanation selitys
     * @param kind ongelman luonne (mittausongelma tai toiminnallinen vika)
     * @param reference viitearvo
     * @param action korjausehdotus
     */
    private fun withAdvice(
        title: String,
        explanation: String,
        kind: String,
        reference: String,
        action: String,
    ): Assessment {
        val text = listOf(explanation, reference, action)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        return Assessment(
            level = AssessmentLevel.Warning,
            title = title,
            explanation = text,
            kind = kind,
            reference = if (reference.isBlank()) null else reference,
            action = if (action.isBlank()) null else action,
        )
    }

    /**
     * Lähestymislämpötilan korjausehdotus.
     *
     * Pieni lähestymislämpö on ensin mittausongelma: mitattua lämpötilaa ei
     * voi erottaa kylmäaineen kylläislämpötilasta.
     */
    private fun approachAction(): String =
        "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla, " +
            "anturien mittauspaikka sekä painemittauksen tarkkuus. Jos lukemat ovat kunnossa, " +
            "tarkista kylmäaineen määrä: vajaus kasvattaa tulistusta ja pienentää lähestymistä."

    /**
     * Liuospuolen lämpötilaeron korjausehdotus.
     *
     * Lämpöteho lasketaan lämpötilaerosta, joten pieni ero on ensin
     * mittausongelma. Jos lukemat ovat kunnossa, virtaama on liian suuri.
     */
    private fun fluidDeltaAction(): String =
        "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla sekä " +
            "anturien mittauspaikka (eri putkiosilla, ei samassa). Jos lukemat ovat kunnossa, " +
            "tarkista liuospuolen virtaama: liian suuri virtaama piekentää lämpötilaeroa."

    /**
     * Kylmäaineelle suuntaa-antava painesuhteen vaihteluväli.
     *
     * Lasketaan höyrystymislämpöjen 0–7 °C ja lauhdumislämpöjen 35–55 °C
     * kautta, kuten PC-sovelluksessa.
     *
     * @param fluid kylmäaine
     * @param properties kylmäaineen termodynamiikka
     */
    private fun ratioRange(fluid: String, properties: RefrigerantProperties): Pair<Double, Double>? {
        val ratios = mutableListOf<Double>()
        for (evap in listOf(0.0, 3.0, 5.0, 7.0)) {
            for (cond in listOf(35.0, 40.0, 45.0, 50.0, 55.0)) {
                val low = properties.saturationPressureForTemperature(fluid, evap, bubble = false)
                val high = properties.saturationPressureForTemperature(fluid, cond, bubble = true)
                if (low == null || high == null || low <= 0) continue
                ratios.add(high / low)
            }
        }
        if (ratios.isEmpty()) return null
        return ratios.min() to ratios.max()
    }

    /**
     * Lähestymislämpötilan varoitusteksti.
     *
     * Lähestymislämpötila on lämpönvaihtimen toisen puolen ja kylmäaineen
     * kylläislämpötilan ero. Se ei esiinny lämpötehon laskennassa, joten siitä
     * ei voi päätellä lämpötehon virheriskiä. Pieni ero tarkoittaa, että mitattu
     * lämpötila on käytännössä kylmäaineen kylläislämpötila: yhden asteen virhe
     * on moninkertainen itse lämpötilaeroon nähden.
     *
     * Teksti nimeää lämmönvaihtimen, väliaineen ja lämpötilaparin, jotta
     * lukija tietää mistä lukemasta on kyse.
     *
     * @param deltaK lähestymislämpötila (K)
     * @param genitive lämmönvaihtimen genetiivi (höyrystimen/lauhduttimen)
     * @param medium väliaineen nimi
     * @param outC mitattu lähtölämpötila (°C)
     * @param saturationC kylmäaineen kylläislämpötila (°C)
     * @param saturationName kylläislämpötilan nimi (höyrystymislämpö/lauhdumislämpö)
     */
    private fun approachWarning(
        deltaK: Double,
        genitive: String,
        medium: String,
        outC: Double?,
        saturationC: Double?,
        saturationName: String,
    ): String {
        val shown = roundedDelta(deltaK)
        val impact = if (shown < 1.0) {
            "on noin ${roundPercent(1.0 / shown)}-kertainen"
        } else {
            "on noin ${roundPercent(100.0 / shown)} %"
        }
        return "${capitalize(genitive)} lähestymislämpö on pieni (${deltaText(shown)} K): " +
            "mitattu lähtölämpötila ${outC?.let { tempText(it) } ?: "—"} °C " +
            "(${medium.lowercase()}) ja kylmäaineen $saturationName " +
            "${saturationC?.let { tempText(it) } ?: "—"} °C. " +
            "Lähestymislämpö kertoo, kuinka lähellä lämmönvaihtimen toinen puoli pääsee " +
            "kylmäaineen kylläispisteeseen. Pieni arvo tarkoittaa, ettei mitattua lämpötilaa " +
            "voi erottaa kylläislämpötilasta: yhden asteen mittausvirhe $impact itse " +
            "lämpötilaeroon nähden, joten $genitive lämpötehoa ei voi pitää luotettavana. " +
            "Varmista antureiden eristäminen, asennus lämpötahnalla ja eristyksellä " +
            "putken pinnalle sekä painemittauksen tarkkuus."
    }

    /**
     * Liuospuolen lämpötilaeron varoitusteksti.
     *
     * Lämpöteho lasketaan liuospuolelta lämpötilaeron kautta
     * (Q = m_dot · cp · ΔT), joten yhden asteen mittausvirhe muuttaa lämpötehoa
     * suhteellisesti noin 100 / ΔT prosenttia.
     *
     * @param deltaK liuospuolen lämpötilaero (K)
     * @param genitive lämmönvaihtimen genetiivi (höyrystimen/lauhduttimen)
     * @param medium väliaineen nimi
     */
    private fun fluidDeltaWarning(deltaK: Double, genitive: String, medium: String): String {
        val shown = roundedDelta(deltaK)
        val percent = roundPercent(100.0 / shown).coerceIn(1, 9999)
        return "${capitalize(genitive)} lämpötilaero on pieni (${deltaText(shown)} K, " +
            "${medium.lowercase()}): lämpöteho lasketaan tästä lämpötilaerosta " +
            "(Q = m_dot · cp · ΔT), joten yhden asteen mittausvirhe muuttaa lämpötehoa " +
            "noin $percent %:lla. Varmista antureiden eristäminen ja asennus lämpötahnalla " +
            "ja eristyksellä putken pinnalle."
    }

    /**
     * Lämpötila yhden desimaalin tarkkuudella suomalaisella desimaalipilkulla.
     *
     * @param value lämpötila (°C)
     */
    private fun tempText(value: Double): String =
        String.format(java.util.Locale("fi", "FI"), "%.1f", value)

    /**
     * Iso alkkiraha suomalaiseen lauseeseen.
     *
     * @param value teksti
     */
    private fun capitalize(value: String): String =
        if (value.isEmpty()) value else value[0].uppercase() + value.substring(1)

    /**
     * Pyöristää luvun puolilukua ylöspäin samaan tapaa kuin PC ja web.
     *
     * @param value arvo
     */
    private fun roundPercent(value: Double): Int = Math.floor(value + 0.5).toInt()

    /**
     * Pyöristetty lämpötilaero, jota käytetään suhteiden laskennassa.
     *
     * Pyöristys tehdään ennen suhteen laskentaa, jotta luku, joka näytetään,
     * vastaa myös sitä, mitä lukija laskee käsin.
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
     * Alle yhden kelvinin ero näytetään kahdella desimaalilla, jotta se vastaa
     * käsin laskettavaa suhdetta.
     *
     * @param magnitude lämpötilaero (K)
     */
    private fun deltaText(magnitude: Double): String =
        if (magnitude < 1.0) f2(magnitude) else f(magnitude)

    /**
     * Muotoilee luvun suomalaisella desimaalipilkulla.
     *
     * @param value arvo
     */
    private fun f(value: Double): String =
        String.format(Locale("fi", "FI"), "%.1f", if (value.isFinite()) value else 0.0)

    /**
     * Muotoilee luvun suomalaisella desimaalipilkulla kahdella desimaalilla.
     *
     * @param value arvo
     */
    private fun f2(value: Double): String =
        String.format(Locale("fi", "FI"), "%.2f", if (value.isFinite()) value else 0.0)
}
