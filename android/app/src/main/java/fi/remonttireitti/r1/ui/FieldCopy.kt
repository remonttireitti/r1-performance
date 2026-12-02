package fi.remonttireitti.r1.ui

import fi.remonttireitti.r1.measurement.IlpSuctionEstimate
import fi.remonttireitti.r1.measurement.Assessment
import fi.remonttireitti.r1.measurement.AssessmentLevel
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SensorStatus
import fi.remonttireitti.r1.power.Esp32Protocol
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tabletin kenttäkäytön tekstit.
 *
 * Tabletti on välittäjä: se näyttää mittarien ja pilven tilan, live-lukemat
 * ja tallennusjakson. Diagnoosi ja projektin asetukset tulevat bc-smartappista.
 * Nämä funktiot vain muotoilevat jo lasketun tilan suomeksi. Ne eivät laske
 * uusia suureita eivätkä muuta tallennusmuotoa.
 */

/** Vihreä, punainen tai harmaa tila valmiusrivillä ja laitekortissa. */
enum class ReadyTone {
    /** Kunnossa. */
    Ready,

    /** Puuttuu tai ei yhteyttä. Käyttäjä voi korjata tämän. */
    Missing,

    /** Ei koske tätä projektia, tai tila ei ole vielä selvillä. */
    Idle,
}

/** Valmiuslistan rivi. Järjestys on näytön järjestys. */
enum class ReadyId {
    Project,
    Testo,
    Electrical,
    Cloud,
}

/**
 * Laitekortti, johon valmiusrivi tai yläreunan pilleri vie.
 */
enum class DeviceTarget {
    Testo,
    Electrical,
    EspPressure,
    EspTemp,
    Cloud,
    Battery,
}

/** Yksi valmiusrivi. */
data class ReadyRow(
    val id: ReadyId,
    val title: String,
    val status: String,
    val tone: ReadyTone,
)

/** Tulostaulun ryhmä. Nimet ovat samat kuin kenttäohjeessa. */
enum class ResultGroup(val title: String) {
    Power("Teho ja COP"),
    Circuit("Kylmäpiiri"),
    Air("Ilmapuoli"),
}

/** Yksi näytettävä tulosrivi. Tyhjää arvoa ei luoda lainkaan. */
data class MetricLine(
    val group: ResultGroup,
    val label: String,
    val value: String,
)

/**
 * Jo lasketut luvut tulostaulua varten.
 *
 * Null tarkoittaa, ettei lukemaa ole. Funktio ei laske uutta arvoa.
 */
data class MetricInput(
    val powerKw: Double? = null,
    val circuitCop: Double? = null,
    val sideCop: Double? = null,
    val condSideCop: Double? = null,
    val heatingMode: Boolean = false,
    val superheatK: Double? = null,
    val subcoolingK: Double? = null,
    val evaporationC: Double? = null,
    val condensingC: Double? = null,
    val massFlowKgS: Double? = null,
    val coolingKw: Double? = null,
    val evapCapacityKw: Double? = null,
    val condCapacityKw: Double? = null,
    val approachEvapK: Double? = null,
    val approachCondK: Double? = null,
    val balanceDeviationPct: Double? = null,
    val balanceRefrigerantKw: Double? = null,
    val balanceFluidKw: Double? = null,
    val undercharged: Boolean = false,
    val overcharged: Boolean = false,
)

/** Ystävällinen virhe ja tekninen alkuperäisviesti. */
data class FriendlyError(
    val summary: String,
    val detail: String,
)

/** Mistä yhteydestä virhe tuli, jotta teksti osuu oikeaan laitteeseen. */
enum class ErrorPlace {
    Cloud,
    Testo,
    Meter,
}

/** Arvion näyttö: pikakatsaus, puutelista ja varsinaiset havainnot. */
data class AssessmentView(
    val quickLook: Boolean,
    val banner: String,
    val missing: List<String>,
    val cards: List<Assessment>,
)

/** Vakio: projektin asetuksia ei muuteta tabletilla. */
const val WEB_EDIT_HINT = "Muokkaa web-projektissa"

/** Tyhjä tulos- ja arvio-tila, kun anturidataa ei ole. */
const val EMPTY_READINGS_HINT = "Yhdistä Testo-anturit tai syötä arvot käsin"

/** Pilven verkkovirheen vakioteksti. */
const val CLOUD_OFFLINE_HINT =
    "Ei nettiyhteyttä – mittaukset tallentuvat tablettiin ja lähetetään myöhemmin"

/**
 * Yksi tallennustila koko näytölle.
 *
 * @param active onko tallennusjakso käynnissä
 * @param elapsedSeconds kuluneet sekunnit
 */
fun recordingLabel(active: Boolean, elapsedSeconds: Long): String {
    if (!active) return "Ei tallenneta"
    val seconds = elapsedSeconds.coerceAtLeast(0)
    val hh = seconds / 3600
    val mm = (seconds % 3600) / 60
    val ss = seconds % 60
    val clock = if (hh > 0) {
        "%d:%02d:%02d".format(hh, mm, ss)
    } else {
        "%02d:%02d".format(mm, ss)
    }
    return "Tallennus käynnissä $clock"
}

/**
 * Tallennustila sovelluksen tilasta.
 *
 * Kello päivittyy, kun tila päivittyy (sekunnin välein).
 */
fun AppState.recordingCaption(now: Instant = Instant.now()): String {
    val elapsed = recordingStartedAt?.let { started ->
        Duration.between(started, now).seconds
    } ?: 0L
    return recordingLabel(recordingActive, elapsed)
}

/**
 * Valmiusrivit Mittaus-välilehden yläreunaan.
 *
 * Järjestys on kiinteä: projekti, Testo, sähkömittari, pilvi.
 */
fun readiness(
    projectName: String?,
    loading: Boolean,
    testoConnected: Boolean,
    testoStatus: String,
    electricalConnected: Boolean,
    electricalRequired: Boolean,
    electricalDetail: String,
    cloudConnected: Boolean,
): List<ReadyRow> {
    val project = when {
        loading && projectName.isNullOrBlank() ->
            ReadyRow(ReadyId.Project, "Mittausprojekti", "Haetaan projekteja", ReadyTone.Idle)
        !projectName.isNullOrBlank() ->
            ReadyRow(ReadyId.Project, "Mittausprojekti", projectName, ReadyTone.Ready)
        else ->
            ReadyRow(ReadyId.Project, "Mittausprojekti", "Ei valittu", ReadyTone.Missing)
    }
    val testo = if (testoConnected) {
        ReadyRow(
            ReadyId.Testo,
            "Testo-anturit",
            testoStatus.ifBlank { "Yhdistetty" },
            ReadyTone.Ready,
        )
    } else {
        ReadyRow(ReadyId.Testo, "Testo-anturit", "Ei yhteyttä", ReadyTone.Missing)
    }
    val electrical = when {
        !electricalRequired ->
            ReadyRow(ReadyId.Electrical, "Sähkömittari", "Ei käytössä web-projektissa", ReadyTone.Idle)
        electricalConnected ->
            ReadyRow(
                ReadyId.Electrical,
                "Sähkömittari",
                electricalDetail.ifBlank { "Yhdistetty" },
                ReadyTone.Ready,
            )
        else ->
            ReadyRow(ReadyId.Electrical, "Sähkömittari", "Ei yhteyttä", ReadyTone.Missing)
    }
    val cloud = if (cloudConnected) {
        ReadyRow(ReadyId.Cloud, "Nettiyhteys (pilvi)", "Yhteydessä", ReadyTone.Ready)
    } else {
        ReadyRow(
            ReadyId.Cloud,
            "Nettiyhteys (pilvi)",
            "Ei yhteyttä – jää tablettiin",
            ReadyTone.Missing,
        )
    }
    return listOf(project, testo, electrical, cloud)
}

/** Valmiusrivit sovelluksen tilasta. Ei muuta mittauslogiikkaa. */
fun AppState.readinessRows(): List<ReadyRow> {
    val project = projects.firstOrNull { it.id == projectId }
    val connected = powerConnected || shellyConnected ||
        (electricalSource == ElectricalSource.Manual && manualPowerKw != null) ||
        (electricalSource == ElectricalSource.Testo && testoConnected)
    val detail = when {
        powerConnected -> "ESP32-mittasalkku"
        shellyConnected -> "Shelly"
        electricalSource == ElectricalSource.Manual && manualPowerKw != null -> "Käsilukema"
        electricalSource == ElectricalSource.Testo && testoConnected -> "Teston tehokanava"
        else -> "Ei yhteyttä"
    }
    return readiness(
        projectName = project?.name,
        loading = loading,
        testoConnected = testoConnected,
        testoStatus = testoStatusText,
        electricalConnected = connected,
        electricalRequired = project?.electricalEnabled ?: true,
        electricalDetail = detail,
        cloudConnected = cloudConnected,
    )
}

/**
 * ESP32-paineanturin tila Laitteet-kortin otsikossa.
 *
 * Yhdistetty kortti näyttää syöttöjännitteen. Vika ja katkos erottuvat.
 * Vika-arviointi on vain huoltoyhteen kanavasta (A0, matala) ja
 * syöttöjännitteestä. Käyttämättömän A1-kanavan vika ei merkitse
 * laitetta vikaantuneeksi.
 */
fun espPressureStatus(reading: Esp32Protocol.Esp32Pressure?, connected: Boolean): String {
    if (!connected || reading == null) return "Ei yhteyttä"
    if (espPressureHasFault(reading)) return "Vika"
    val volts = reading.supplyVolts?.let { "${fiNumber(it, 2)} V" } ?: return "Yhdistetty"
    return "Yhdistetty · $volts"
}

/**
 * Onko huoltoyhteen paine (A0) tai syöttöjännite vialla.
 *
 * A1 (korkeakanava) voi olla irti tai tyhjä; sen vika ei kuulu tähän.
 */
fun espPressureHasFault(reading: Esp32Protocol.Esp32Pressure): Boolean =
    reading.lowFault || reading.supplyFault

/** Vian tarkennus avatussa kortissa. */
fun espPressureFaultText(reading: Esp32Protocol.Esp32Pressure): String {
    val parts = buildList {
        if (reading.lowFault) add("matalapaine")
        if (reading.supplyFault) add("syöttöjännite")
    }
    return if (parts.isEmpty()) "Ei vikaa" else "Vika: ${parts.joinToString(", ")}"
}

/** Syöttöjännite avatussa kortissa. */
fun espSupplyText(volts: Double?): String =
    if (volts == null) "Syöttöjännite: —" else "Syöttöjännite: ${fiNumber(volts, 2)} V"

/**
 * ESP32-lämpöanturien tila Laitteet-kortin otsikossa.
 *
 * Yhteys on sama paketti kuin paineantureilla. Puuttuva lukema ei ole 0.
 */
fun espTempStatus(reading: Esp32Protocol.Esp32Pressure?, connected: Boolean): String {
    if (!connected || reading == null) return "Ei yhteyttä"
    val count = listOf(
        reading.tSuctionC,
        reading.tDischargeC,
        reading.tExpansionOutC,
        reading.tLiquidC,
        reading.tEvapInC,
        reading.tEvapOutC,
        reading.tCondInC,
        reading.tCondOutC,
    ).count { it != null }
    return if (count == 0) "Yhdistetty · ei lämpötiloja" else "Yhdistetty · $count lämpötilaa"
}

/** Yhden PT1000-kanavan rivi avatussa kortissa. */
fun espTempLine(label: String, value: Double?): String =
    if (value == null) "$label: —" else "$label: ${fiNumber(value, 2)} °C"

/**
 * Ilmanpainenollauksen tila.
 *
 * Muoto on `Nollattu pp.kk. hh:mm` tai `Ei nollattu`.
 */
fun pressureZeroLabel(
    zeroed: Boolean,
    zeroAtEpochSeconds: Long?,
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (!zeroed || zeroAtEpochSeconds == null || zeroAtEpochSeconds <= 0L) return "Ei nollattu"
    val text = DateTimeFormatter.ofPattern("dd.MM. HH:mm")
        .withZone(zone)
        .format(Instant.ofEpochSecond(zeroAtEpochSeconds))
    return "Nollattu $text"
}

/** Rivien nimet, jotka vielä puuttuvat. Harmaita rivejä ei lueta puutteeksi. */
fun missingReadyTitles(rows: List<ReadyRow>): List<String> =
    rows.filter { it.tone == ReadyTone.Missing }.map { it.title }

/**
 * Tiiviin valmiusrivin teksti.
 *
 * Puutteet sanotaan yhdellä rivillä. Kun mikään ei puutu, rivi ei keksi
 * puutelistaa. Tallennuksen kello on erillään, jotta puutelista pysyy näkyvissä.
 */
fun readinessStripText(rows: List<ReadyRow>): String {
    val missing = missingReadyTitles(rows)
    return if (missing.isEmpty()) "Valmis" else "Puuttuu: ${missing.joinToString(", ")}"
}

/**
 * Live-laatan lukema.
 *
 * Sähköteho luetaan samasta arvosta kuin tulostaulun Sähköteho
 * (Shellyn tai ESP32:n kokonaisteho, Testo tai käsilukema).
 * Anturitilan kartta ei sisällä sähkötehoa, joten laatta ei saa lukea sitä sieltä:
 * muuten Shelly näyttää "Odottaa anturia", vaikka kokonaisteho on jo tiedossa.
 */
fun liveRoleValue(
    role: ProbeRole,
    sensors: SensorSnapshot,
    effectivePowerKw: Double?,
): Double? = when (role) {
    ProbeRole.ElectricalPower -> effectivePowerKw
    else -> SensorStatus.valueOf(role, sensors)
}

/**
 * Mittausprofiilin nimi PC-sovelluksen säännöllä, kun web-profiilin
 * tunnistetta ei ole ladattu tabletille.
 *
 * Sama jako kuin `MeasurementProfiles.For`: kylmiö, pakastin ja
 * vakioilmastointikone käyttävät koneikkoprofiilia, ilma-ilmalämpöpumppu
 * tai mittaamaton korkeapaine jäähdytysprofiilia, muut täyttä piiriä.
 */
fun webProfileLabel(equipmentType: String, highPressureMeasured: Boolean?): String = when {
    equipmentType == "cold_room" || equipmentType == "freezer" || equipmentType == "air_conditioner" ->
        "Kylmä- ja pakastekoneikot"
    equipmentType == "air_to_air_hp" || highPressureMeasured == false ->
        "Ilma-ilmalämpöpumppu (jäähdytys)"
    else -> "Täysi kylmäpiiri + nesteet"
}

/**
 * Tulostaulu: vain rivit, joilla on lukema, ryhmiteltyinä.
 *
 * Nimikkeet vastaavat PC-sovelluksen laskentaikkunaa (Sähköteho, COP,
 * Tulistus, Alijäähdytys, Höyrystyminen, Lauhtuminen, Massavirta, Kylmäteho).
 */
fun metricLines(input: MetricInput): List<MetricLine> {
    val lines = mutableListOf<MetricLine>()
    input.powerKw?.let { lines += MetricLine(ResultGroup.Power, "Sähköteho", "${fiNumber(it, 2)} kW") }
    val cop = input.circuitCop ?: if (input.heatingMode) input.condSideCop else input.sideCop
    if (cop != null) {
        val suffix = if (input.circuitCop == null) " (lämpötehosta)" else ""
        lines += MetricLine(ResultGroup.Power, "COP", fiNumber(cop, 2) + suffix)
    }
    input.superheatK?.let { lines += MetricLine(ResultGroup.Circuit, "Tulistus", "${fiNumber(it, 2)} K") }
    input.subcoolingK?.let { lines += MetricLine(ResultGroup.Circuit, "Alijäähdytys", "${fiNumber(it, 2)} K") }
    input.evaporationC?.let { lines += MetricLine(ResultGroup.Circuit, "Höyrystyminen", "${fiNumber(it, 2)} °C") }
    input.condensingC?.let { lines += MetricLine(ResultGroup.Circuit, "Lauhtuminen", "${fiNumber(it, 2)} °C") }
    input.massFlowKgS?.let { lines += MetricLine(ResultGroup.Circuit, "Massavirta", "${fiNumber(it, 4)} kg/s") }
    input.coolingKw?.let { lines += MetricLine(ResultGroup.Circuit, "Kylmäteho", "${fiNumber(it, 2)} kW") }
    input.approachEvapK?.let {
        lines += MetricLine(ResultGroup.Circuit, "Lähestymislämpö höyrystin", "${fiNumber(it, 1)} K")
    }
    input.approachCondK?.let {
        lines += MetricLine(ResultGroup.Circuit, "Lähestymislämpö lauhdutin", "${fiNumber(it, 1)} K")
    }
    input.balanceDeviationPct?.let {
        lines += MetricLine(ResultGroup.Circuit, "Energiatasapainon poikkeama", "${fiNumber(it, 1)} %")
    }
    val refrigerant = input.balanceRefrigerantKw
    val fluid = input.balanceFluidKw
    if (refrigerant != null && fluid != null) {
        lines += MetricLine(
            ResultGroup.Circuit,
            "Energiatasapaino (kylmäaine / liuos)",
            "${fiNumber(refrigerant, 2)} kW / ${fiNumber(fluid, 2)} kW",
        )
    }
    when {
        input.undercharged -> lines += MetricLine(ResultGroup.Circuit, "Kylmäaineen määrä", "vajaa")
        input.overcharged -> lines += MetricLine(ResultGroup.Circuit, "Kylmäaineen määrä", "ylitäyttynä")
    }
    input.evapCapacityKw?.let {
        lines += MetricLine(ResultGroup.Air, "Ilmapuolen teho", "${fiNumber(it, 2)} kW")
    }
    input.condCapacityKw?.let {
        lines += MetricLine(ResultGroup.Air, "Lauhdutinpuolen teho", "${fiNumber(it, 2)} kW")
    }
    if (input.sideCop != null && input.sideCop != input.circuitCop && input.sideCop != cop) {
        lines += MetricLine(ResultGroup.Air, "Ilmapuolen COP", fiNumber(input.sideCop, 2))
    }
    if (input.condSideCop != null && input.heatingMode && input.condSideCop != cop) {
        lines += MetricLine(ResultGroup.Air, "Lauhdutinpuolen COP", fiNumber(input.condSideCop, 2))
    }
    return lines
}

/** Tulostaulu sovelluksen tilasta. */
fun AppState.metricLines(): List<MetricLine> = metricLines(
    MetricInput(
        powerKw = effectivePowerKw,
        circuitCop = cop?.cop,
        sideCop = sideCop,
        condSideCop = condSideCop,
        heatingMode = heatingMode,
        superheatK = cop?.superheatK,
        subcoolingK = cop?.subcoolingK,
        evaporationC = cop?.evaporationTempC,
        condensingC = cop?.condensingTempC,
        massFlowKgS = cop?.massFlowKgS,
        coolingKw = cop?.coolingCapacityKw,
        evapCapacityKw = evapCapacityKw,
        condCapacityKw = condCapacityKw,
        approachEvapK = analysis.approach.evaporatorK,
        approachCondK = analysis.approach.condenserK,
        balanceDeviationPct = analysis.balance.deviationPct,
        balanceRefrigerantKw = analysis.balance.refrigerantKw,
        balanceFluidKw = analysis.balance.fluidKw,
        undercharged = analysis.charge.undercharged,
        overcharged = analysis.charge.overcharged,
    ),
)

/**
 * Poimii "Puuttuu: a, b." -listan selityksestä.
 *
 * Palauttaa tyhjän listan, jos lausetta ei ole.
 */
fun parseMissingList(text: String): List<String> {
    val marker = "Puuttuu:"
    val index = text.indexOf(marker)
    if (index < 0) return emptyList()
    val rest = text.substring(index + marker.length)
    val chunk = rest.substringBefore('.').substringBefore(';')
    return chunk.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

private val quickLookTitles = setOf("Analyysi ei ole palvelimelta")

/**
 * Arvio näytettäväksi.
 *
 * RAJAUS-laatikot kootaan yhdeksi puutelistaksi. Palvelimen havainnot
 * näytetään korteissa. Jos analyysi ei ole palvelimelta, banneri sanoo
 * sen olevan pikakatsaus, ei diagnoosi.
 */
fun presentAssessments(assessments: List<Assessment>, source: String): AssessmentView {
    val quickLook = assessments.any { it.title in quickLookTitles } ||
        source.contains("pikakartoitus") ||
        source.contains("pikakatsaus") ||
        (source.isNotBlank() && !source.contains("palvelimella"))
    val missing = linkedSetOf<String>()
    val cards = mutableListOf<Assessment>()
    assessments.forEach { item ->
        val limitation = item.level == AssessmentLevel.Limitation
        if (!limitation) {
            cards += item
            return@forEach
        }
        if (item.title in quickLookTitles) return@forEach
        val parsed = parseMissingList(item.explanation)
        if (parsed.isNotEmpty()) {
            missing += parsed
        } else if (item.title != "Arvio on osittainen" && item.title.isNotBlank()) {
            missing += item.title
        }
    }
    if (missing.isEmpty() && cards.isEmpty()) {
        missing += EMPTY_READINGS_HINT
    }
    val banner = if (quickLook) {
        "Pikakatsaus. Tämä ei ole bc-smartappin diagnoosi. Varsinainen diagnoosi " +
            "tulee palvelimelta, kun mittaustrendi on vakaa."
    } else {
        source
    }
    return AssessmentView(
        quickLook = quickLook,
        banner = banner,
        missing = missing.toList(),
        cards = cards,
    )
}

/**
 * Teknisestä virheestä lyhyt suomenkielinen tila.
 *
 * Verkkovirhe (nimipalvelu, aikakatkaisu, yhteys) saa vakiotekstin.
 * Muu viesti näytetään sellaisenaan, jos se on jo käyttäjälle tarkoitettu.
 * Alkuperäinen viesti säilyy lisätiedoissa, kun tekstiä on tiivistetty.
 */
fun friendlyError(raw: String?, place: ErrorPlace): FriendlyError? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (!isLinkFailure(text)) return FriendlyError(text, text)
    val summary = when (place) {
        ErrorPlace.Testo ->
            "Testo Smart ei vastaa – tarkista että sovellus on auki samassa verkossa"
        ErrorPlace.Meter ->
            "Sähkömittari ei vastaa – tarkista osoite ja lähiverkko"
        ErrorPlace.Cloud -> CLOUD_OFFLINE_HINT
    }
    return FriendlyError(summary, text)
}

/** Onko viesti yhteys- tai nimipalveluvirhe, ei sovelluksen oma suomenkielinen huomautus. */
fun isLinkFailure(raw: String): Boolean {
    val text = raw.lowercase()
    val markers = listOf(
        "unknownhost",
        "unable to resolve",
        "no address associated",
        "timeout",
        "timed out",
        "failed to connect",
        "connectexception",
        "connection refused",
        "connection reset",
        "network is unreachable",
        "no route to host",
        "enotfound",
        "software caused connection abort",
        "failed to connect to",
    )
    return markers.any { text.contains(it) }
}

/**
 * Mittaus-näkymän tilarivi, sama idea kuin verkossa (#399 / #407).
 *
 * Sähköteho on mitattu. Lämpö- tai jäähdytysteho ja COP näytetään vain,
 * kun ilmamäärä (tai muu teholaskenta) on olemassa: 700 m³/h -oletusta
 * ei käytetä, puuttuva arvo on "—".
 */
data class LiveRunStatus(
    val modeText: String,
    val electricalKw: Double?,
    val powerLabel: String,
    val powerKw: Double?,
    val cop: Double?,
)

fun liveRunStatus(
    heatingMode: Boolean,
    defrosting: Boolean,
    electricalKw: Double?,
    ratedPowerW: Double? = null,
    evapCapacityKw: Double? = null,
    condCapacityKw: Double? = null,
    circuitCop: Double? = null,
    sideCop: Double? = null,
    condSideCop: Double? = null,
): LiveRunStatus {
    val idle = IlpSuctionEstimate.electricallyIdle(electricalKw, ratedPowerW)
    val modeText = when {
        defrosting -> "Sulatus"
        idle -> "Pois"
        heatingMode -> "Lämmitys päällä"
        else -> "Jäähdytys päällä"
    }
    val powerKw = (if (heatingMode) condCapacityKw else evapCapacityKw)?.takeIf { it > 0.0 }
    val cop = (circuitCop ?: if (heatingMode) condSideCop else sideCop)
        ?.takeIf { it > 0.0 && powerKw != null }
    return LiveRunStatus(
        modeText = modeText,
        electricalKw = electricalKw,
        powerLabel = if (heatingMode) "Lämpöteho" else "Jäähdytysteho",
        powerKw = powerKw,
        cop = cop,
    )
}

fun liveRunStatusValue(value: Double?, unit: String = "kW"): String =
    value?.let { "${fiNumber(it, 2)}${if (unit.isEmpty()) "" else " $unit"}" } ?: "—"
