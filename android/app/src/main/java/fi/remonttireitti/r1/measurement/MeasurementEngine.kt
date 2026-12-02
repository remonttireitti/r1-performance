package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.compressor.Compressor
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.data.CalculatedSample
import fi.remonttireitti.r1.data.ChargeSample
import fi.remonttireitti.r1.data.ElectricalSample
import fi.remonttireitti.r1.data.RefrigerantSample
import fi.remonttireitti.r1.data.Sample
import fi.remonttireitti.r1.data.Timestamps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Mittausmoottorin tila. */
data class MeasurementState(
    val running: Boolean = false,
    val refrigerant: String = "R410A",
    /** R1-laitteen tyyppi (ilma-vesi / vesi-vesi). */
    val deviceType: DeviceType = DeviceType.AirToWater,
    /** Kompressorin sähkösyöttö: 1 vaihe tai 3 vaihe. */
    val supplyPhase: SupplyPhase = SupplyPhase.ThreePhase,
    /**
     * Sähkömittarin mittauskanava.
     *
     * 1-vaiheisessa Shelly-mittauksessa kanavaa ei käytetä: laskenta ja
     * tallennus ottavat aina vaiheen C/L3. Muut vaiheet voidaan silti
     * näyttää. 3-vaihetilanteessa kanava ei vaikuta, sillä vaiheet
     * summataan. null = oletus.
     */
    val electricalChannel: Int? = null,
    /** Valittu kompressori (EN12900-kertoimella tai pyyhkäisytilavuudella). */
    val compressor: Compressor? = null,
    /** Yleistilan pyyhkäisytilavuus (m3/h), kun valmistajan tietoja ei käytetä. */
    val genericDisplacementM3h: Double? = null,
    /** Yleistilan volumetrinen hyötysuhde. */
    val genericVolumetricEfficiency: Double = CopCalculator.CompressorSetup.DEFAULT_VOLUMETRIC_EFFICIENCY,
    val sensors: SensorSnapshot = SensorSnapshot(),
    /**
     * Käsin syötetyt arvot.
     *
     * Ne täydentävät antureita: arvoa käytetään vain, kun anturi ei lähetä
     * lukemaa. Käsinarvot eivät lähde pilveen eivätkä kuulu trendiin.
     */
    val manualSensors: SensorSnapshot = SensorSnapshot(),
    /**
     * Projektin käsinsyötetyt arvot.
     *
     * Ne täydentävät sekä antureita että käsin syötettyjä arvoja: arvoa
     * käytetään vain, kun sitä ei saada muualta. Ne eivät lähde pilveen eivätkä
     * kuulu trendiin.
     */
    val projectSensors: SensorSnapshot = SensorSnapshot(),
    /**
     * Projektin käsinsyötetty sähköteho (kW).
     *
     * Käytetään, kun sähkömittaria ei ole yhdistetty.
     */
    val projectPowerKw: Double? = null,
    /** Projektin käsinsyötetty sähkövirta (A). */
    val projectCurrentA: Double? = null,
    /** Projektin käsinsyötetty jännite (V). */
    val projectVoltageV: Double? = null,
    /** Projektin käsinsyötetty tehokerroin (cos φ). */
    val projectPowerFactor: Double? = null,
    val electrical: ThreePhaseElectrical? = null,
    /** Kylmäaineen määrä: vaaka ja lisäykset. */
    val scale: ScaleState = ScaleState(),
    /** Mista sähköteho otetaan. */
    val electricalSource: ElectricalSource = ElectricalSource.Esp32,
    /** Käsin syötetty sähköteho (kW), kun lähde on [ElectricalSource.Manual]. */
    val manualPowerKw: Double? = null,
    /** Käsin syötetty sähkövirta (A). */
    val manualCurrentA: Double? = null,
    /** Käsin syötetty jännite (V). */
    val manualVoltageV: Double? = null,
    /** Käsin syötetty tehokerroin (cos φ). */
    val manualPowerFactor: Double? = null,
    /** Vertailu-COP sähkötehon arviointiin ilmanvirtauksesta. */
    val referenceCop: Double = DEFAULT_REFERENCE_COP,
    /**
     * Mitataanko kylmäaineen korkeapaine.
     *
     * Ilmalämpöpumpuissa korkeapaine jää usein mittaamatta. Kun sitä ei
     * mitata, kylmäaineen tilaa (tulistus, alijäähdytys) ei voi laskea, mutta
     * lämpöteho saadaan puolen lämpötiloista ja virtauksesta.
     */
    val highPressureMeasured: Boolean = true,
    /** Automaattinen ILP-tilan tulkinta sallitaan vain ILP-projekteissa. */
    val automaticIlpMode: Boolean = false,
    /**
     * Käsin valittu ILP:n toimintila.
     *
     * null = automaattinen tunnistus. Käsin valittu tila ohjaa laskennan ja
     * voittaa automaattisen tunnistuksen, koska automaattinen tunnistus
     * sotkee laitetta, kun ilma-anturi vilkkuu tai kylmäaineen paine lukee
     * hetkellisesti.
     */
    val manualIlpMode: Boolean? = null,
    /**
     * Mitataanko lämmitystoimintoa.
     *
     * Ilma-ilmalämpöpumpussa lämmityksessä höyrystin ja lauhdutin vaihtavat
     * paikka: lämpöteho mitataan siseyksikön eli lämmityksessä höyrystin
     * puolelta.
     */
    val heatingMode: Boolean = false,
    /**
     * Onko ILP:n toimintila varmistettu.
     *
     * Automaattisessa tunnistuksessa tila varmistuu, kun kylmäaineen
     * lämpötilat tai ilman lämpötilaero sanovat saman kuin nykyinen tila, tai
     * kun tila on vaihdettu kahden yhtäpitävän lukeman jälkeen. Epäselvässä
     * tilassa johdettuja arvoja (esim. sisäkennon lämpötila) ei näytetä.
     */
    val ilpModeConfirmed: Boolean = false,
    /** Sulatus päätellään lämmityksen aikaisesta lämpötilakäyttäytymisestä. */
    val defrosting: Boolean = false,
    val cop: CopCalculator.Result? = null,
    /** Höyrystinpuolen lämpöteho (kW) - ilma- tai vesipuolelta. */
    val evapCapacityKw: Double? = null,
    /** Lauhdutinpuolen lämpöteho (kW). */
    val condCapacityKw: Double? = null,
    /** Höyrystinpuolen tehon laskentamenetelmä (näytetään käyttäjälle). */
    val evapCapacityMethod: String? = null,
    /** Lauhdutinpuolen tehon laskentamenetelmä (näytetään käyttäjälle). */
    val condCapacityMethod: String? = null,
    /** COP ilma- tai vesipuolen lämpötehosta. */
    val sideCop: Double? = null,
    /** Lauhdutinpuolen lämmönluovutus sähkötehoa kohden. */
    val condSideCop: Double? = null,
    val lastSampleAt: Long? = null,
    val pendingUpload: Int = 0,
    val error: String? = null,
) {
    companion object {
        /** Vertailu-COP, jota käytetään sähkötehon arviointiin. */
        const val DEFAULT_REFERENCE_COP = 3.0
    }
}

/**
 * Yhdistää Testo-anturit, sähkömittarin ja COP-laskennan yhdeksi
 * mittausvirraksi.
 *
 * Työnkulku:
 *  1. Testo-antureista luetaan paineet, lämpötilat ja ilmanvirtaus.
 *  2. ESP32-mittasalkusta luetaan sähköteho (1 tai 3 vaihe).
 *  3. Lasketaan COP kylmäpiirin entalpiamuutoksesta ja tarvittaessa
 *     ilma-/vesipuolen lämpötehosta.
 *  4. Näyte tallennetaan offline-jonoon ja lähetetään pilveen.
 */
class MeasurementEngine(
    private val calculator: CopCalculator,
    /** Ajanlähde (testit voivat antaa oman kellon). */
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        /** Ilmapuolen teho laskettu märän ilman entalpiasta. */
        const val METHOD_MOIST_AIR = "märä ilma (entalpia)"

        /** Ilmapuolen teho laskettu kuivan ilman lämpötilaerosta. */
        const val METHOD_DRY_AIR = "kuiva ilma (ΔT)"

        /**
         * Kerroin, jolla yhden vaiheen mittaus muunnetaan 3-vaiheiseksi.
         *
         * Testo mittaa 3-vaiheisessa koneessa vain yhden vaiheen, joten
         * kokonaisteho arvioidaan kertomalla kolmella. Vaiheet oletetaan
         * tasapainossa: sallittu poikkeama on 5 %.
         */
        const val PHASE_BALANCE_FACTOR = 3.0

        /** Vesipuolen teho laskettu nestevirtauksesta ja lämpötilaerosta. */
        const val METHOD_WATER = "vesi"

        /** Historian pisteiden minimiväli (ms). */
        const val HISTORY_INTERVAL_MS = 2_000L

        /**
         * Ilman lämpötilaerosta tehtävän tilavaihdon vahvistus.
         *
         * Kahden peräkkäisen lukeman on sanottava samaa, jotta yksi poikkeava
         * lukema ei vaihda tilaa.
         */
        const val ILP_MODE_CONFIRMATIONS = 2

        /** Jos arvot eivät muutu, uusi piste lisätään tämän välein. */
        const val HISTORY_IDLE_MAX_MS = 60_000L
    }

    private val _state = MutableStateFlow(MeasurementState())
    val state: StateFlow<MeasurementState> = _state.asStateFlow()

    /** Mittauksen historia (kaavio). */
    val history = SampleHistory()

    /** Milloin viimeisin historiapiste lisättiin. */
    private var lastHistoryAtMillis = 0L
    private var ilpModeCandidate: Boolean? = null
    private var ilpModeCandidateCount = 0
    private var previousIndoorDelta: Double? = null

    /**
     * Päivittää anturilukemat ja laskee COP:n.
     *
     * @return laskennan tulos, jos kaikki tarvittavat arvot olivat saatavilla
     */
    fun updateSensors(snapshot: SensorSnapshot): CopCalculator.Result? {
        val before = _state.value
        val current = detectIlpMode(before, snapshot)
        val effective = calculationSensors(snapshot.mergeMissing(current.manualSensors).mergeMissing(current.projectSensors), current)
        val sides = computeSideCapacities(effective)
        val result = calculateRefrigerantCop(current, effective)
        val powerKw = effectivePowerKw(current, effective, sides)
        _state.value = current.copy(
            sensors = snapshot,
            cop = result,
            evapCapacityKw = sides.evapCapacityKw,
            condCapacityKw = sides.condCapacityKw,
            evapCapacityMethod = sides.evapMethod,
            condCapacityMethod = sides.condMethod,
            sideCop = AirflowCapacity.cop(sides.evapCapacityKw, powerKw),
            condSideCop = condSideCop(sides.condCapacityKw, powerKw),
        )
        recordHistoryPoint()
        return result
    }

    /**
     * Asettaa käsin syötetyn arvon ja laskee COP:n uudelleen.
     *
     * Käsinarvo täydentää anturin: sitä käytetään vain, kun anturi ei
     * lähetä lukemaa. Tyhjä arvo poistaa käsinarvon.
     *
     * @param key mittauspiste
     * @param value arvo tai null
     */
    fun setManualSensor(key: ManualSensorKey, value: Double?) {
        val current = _state.value
        val manual = key.apply(current.manualSensors, value)
        _state.value = current.copy(manualSensors = manual)
        recalculate()
    }

    /**
     * Antureiden, käsinarvojen ja projektin arvojen yhdistelmä.
     *
     * Järjestys on aina sama: anturi ennen, käsin syötetty arvo sitten ja
     * projektin arvo viimeisenä.
     *
     * @param current moottorin tila
     * @return arvot, joita laskennassa käytetään
     */
    fun effectiveSensors(current: MeasurementState = _state.value): SensorSnapshot =
        calculationSensors(current.sensors.mergeMissing(current.manualSensors).mergeMissing(current.projectSensors), current)

    /**
     * Asettaa projektin käsinsyötetyt arvot ja laskee COP:n uudelleen.
     *
     * Arvot täydentävät antureita: mitattua arvoa ei korvata. Käyttäjän
     * sovellukseen syöttämä arvo voittaa projektin arvon.
     *
     * @param values projektin arvot
     */
    fun setProjectValues(values: ProjectManualValues) {
        _state.value = _state.value.copy(
            projectSensors = values.sensors,
            projectPowerKw = values.electricalPowerKw,
            projectCurrentA = values.electricalCurrentA,
            projectVoltageV = values.electricalVoltageV,
            projectPowerFactor = values.electricalPowerFactor,
        )
        recalculate()
    }

    /** Päivittää sähkömittarin lukeman ja laskee COP:n uudelleen. */
    fun updateElectrical(electrical: ThreePhaseElectrical) {
        val current = _state.value
        val effective = effectiveSensors(current)
        _state.value = current.copy(
            electrical = electrical,
            cop = calculateRefrigerantCop(current, effective),
        )
        refreshSideCop(current)
        recordHistoryPoint()
    }

    fun setRefrigerant(value: String) {
        _state.value = _state.value.copy(refrigerant = value)
    }

    /** Asettaa R1-laitteen tyypin. */
    fun setDeviceType(value: DeviceType) {
        _state.value = _state.value.copy(deviceType = value)
    }

    /**
     * Asettaa kompressorin sähkösyötön (1 vaihe / 3 vaihe).
     *
     * 1-vaihetilassa mittasalkun kokonaisteho on yhden vaiheen pätöteho.
     * 3-vaihetilassa firmware summaa kolmen vaiheen tehot.
     */
    fun setSupplyPhase(value: SupplyPhase) {
        _state.value = _state.value.copy(supplyPhase = value)
        recalculate()
    }

    /** Asettaa sähkötehon lähteen. */
    fun setElectricalSource(value: ElectricalSource) {
        _state.value = _state.value.copy(electricalSource = value)
        recalculate()
    }

    /**
     * Asettaa, mitataanko kylmäaineen korkeapaine.
     *
     * Kun korkeapainetta ei mitata, kylmäaineen tilaa ei lasketa, mutta
     * lämpöteho ja siitä laskettu tehosuhde ovat käytettävissä.
     */
    fun setHighPressureMeasured(value: Boolean) {
        _state.value = _state.value.copy(highPressureMeasured = value)
        recalculate()
    }

    /**
     * Asettaa mittauksen toiminnon: jäähdytys tai lämmitys.
     *
     * Ilma-ilmalämpöpumpussa lämmityksessä höyrystin ja lauhdutin vaihtavat
     * paikka, joten hyödyllinen lämpöteho mitataan toiselta puolelta.
     */
    fun setHeatingMode(value: Boolean) {
        _state.value = _state.value.copy(heatingMode = value)
        recalculate()
    }

    fun setAutomaticIlpMode(value: Boolean) {
        ilpModeCandidate = null
        ilpModeCandidateCount = 0
        previousIndoorDelta = null
        _state.value = _state.value.copy(
            automaticIlpMode = value,
            heatingMode = false,
            ilpModeConfirmed = false,
            defrosting = false,
        )
        recalculate()
    }

    /**
     * Asettaa käsin valitun ILP:n toimintilan.
     *
     * Käsin valittu tila tulee projektin asetuksista ja voittaa automaattisen
     * tunnistuksen. null palauttaa automaattisen tunnistuksen.
     *
     * @param value true = lämmitys, false = jäähdytys, null = automaattinen
     */
    fun setManualIlpMode(value: Boolean?) {
        val current = _state.value
        val heating = value ?: current.heatingMode
        _state.value = current.copy(
            manualIlpMode = value,
            heatingMode = heating,
            // Käsin valittu tila on aina varmistettu. Automaattiseen
            // tunnistukseen siirryttäessä tila varmistuu vasta uudelleen.
            ilpModeConfirmed = value != null,
            // Jäähdytyksessä ei sulatusta ole.
            defrosting = if (heating) current.defrosting else false,
        )
        recalculate()
    }

    /**
     * Asettaa sähkömittarin mittauskanavan.
     *
     * 1-vaiheisessa Shelly-mittauksessa asetus ei vaikuta: mittaus käyttää
     * aina vaihetta C/L3. 3-vaihetilanteessa kanava ei myöskään vaikuta.
     *
     * @param value kanava 1–3 tai null = oletus
     */
    fun setElectricalChannel(value: Int?) {
        _state.value = _state.value.copy(electricalChannel = value?.takeIf { it in 1..3 })
        recalculate()
    }

    /**
     * Mittauskanava, jota käytetään 1-vaihetilanteessa.
     *
     * Shelly-mittauksessa kanava on aina C/L3, vaikka projektissa olisi
     * vanha oletus (vaihe 1). Muut vaiheet voidaan näyttää, mutta teho
     * ja energia lasketaan ja tallennetaan vain vaiheesta 3. 3-vaihe-
     * tilanteessa kanava ei vaikuta, joten siellä käytetään kanavaa 1.
     *
     * @param current moottorin tila
     * @return kanava 1–3
     */
    fun measurementChannel(current: MeasurementState): Int = when {
        current.supplyPhase.usesThreeMeters -> 1
        current.electricalSource == ElectricalSource.Shelly ->
            ThreePhaseElectrical.DEFAULT_SINGLE_PHASE_CHANNEL
        else -> current.electricalChannel
            ?: ThreePhaseElectrical.DEFAULT_SINGLE_PHASE_CHANNEL
    }

    /**
     * Päättelee ILP:n toimintilan.
     *
     * Tila ratkaistaan näin:
     *  1. Käsin valittu tila projektin asetuksesta.
     *  2. Kylmäaineen lämpötilat: T1 (paksu putki) ja T3 (ulkoyksikön kenno).
     *  3. Sisäyksikön ilman lämpötilaero, vahvistettuna kahdella lukemalla.
     *  4. Edellinen tila, kun mikään yllä oleva ei ratkaise tilaa.
     *
     * Sulatuksessa käytetään lämmityksen kylmäainekiertoa, joten sulatus
     * näkyy lämmitystilana.
     *
     * @param current moottorin tila
     * @param snapshot viimeisin anturilukema
     * @return päivitetty tila
     */
    private fun detectIlpMode(current: MeasurementState, snapshot: SensorSnapshot): MeasurementState {
        if (!current.automaticIlpMode) return current
        // Sisäyksikkö on se puoli, jossa on sekä tulo- että lähtölämpötila.
        val indoorSide = IlpOperatingMode.indoorAirSide(
            snapshot.evapAirInC,
            snapshot.evapAirOutC,
            snapshot.condAirInC,
            snapshot.condAirOutC,
        )
        val indoorDelta = IlpOperatingMode.indoorAirDelta(
            indoorSide,
            if (indoorSide == IlpOperatingMode.Side.Condenser) snapshot.condAirInC else snapshot.evapAirInC,
            if (indoorSide == IlpOperatingMode.Side.Condenser) snapshot.condAirOutC else snapshot.evapAirOutC,
        )
        // Kylmäaineen lämpötilat ovat fyysiset mittauspisteet: T1 on aina
        // kompressorin puolella ja T3 ulkoyksikön kennolla, joten niiden
        // suunta ei riipu siitä, mihin tilaa ollaan arvioimassa.
        val refrigerantMode = IlpOperatingMode.refrigerantMode(snapshot.tSuctionC, snapshot.tLiquidC)
        // Ilman lämpötilaero tarvitsee vahvistuksen, ettei yksi poikkeava
        // lukema vaihda tilaa.
        val airCandidate = if (refrigerantMode != null) null else IlpOperatingMode.indoorAirMode(indoorDelta)
        var confirmedByAir: Boolean? = null
        if (airCandidate == null || airCandidate == current.heatingMode) {
            ilpModeCandidate = null
            ilpModeCandidateCount = 0
        } else if (airCandidate == ilpModeCandidate) {
            ilpModeCandidateCount++
            if (ilpModeCandidateCount >= ILP_MODE_CONFIRMATIONS) {
                confirmedByAir = airCandidate
                ilpModeCandidate = null
                ilpModeCandidateCount = 0
            }
        } else {
            ilpModeCandidate = airCandidate
            ilpModeCandidateCount = 1
        }
        val heating = when {
            current.manualIlpMode != null -> current.manualIlpMode
            refrigerantMode != null -> refrigerantMode
            confirmedByAir != null -> confirmedByAir
            else -> current.heatingMode
        }
        // Tila on varmistettu, kun käsin valittu tila, kylmäaineen lämpötilat
        // tai ilman lämpötilaero sanovat saman kuin nykyinen tila, tai kun tila
        // on vaihdettu kahden yhtäpitävän lukeman jälkeen. Epäselvässä tilassa
        // johdettuja arvoja ei näytetä.
        val confirmed = current.manualIlpMode != null ||
            refrigerantMode != null ||
            (airCandidate != null && airCandidate == current.heatingMode) ||
            confirmedByAir != null
        var defrost = current.defrosting
        if (!heating || (indoorDelta != null && indoorDelta >= IlpOperatingMode.MODE_DELTA_K)) defrost = false
        // Sulatus: lämmityksessä sisäilma lakkaa lämpenemästä, kun ulkoyksikön
        // kenno jäätää. Sisäkennolla ei ole luotettavaa lämpötila-anturia,
        // joten tunnus perustuu yksin ilman lämpötilaeron romahtamiseen:
        // lämmityksen puhallusilma lämpeni ennen vähintään 3 K ja nyt ei lämene
        // enää lainkaan.
        if (IlpOperatingMode.defrostDetected(heating, indoorDelta, previousIndoorDelta)) defrost = true
        previousIndoorDelta = indoorDelta
        return current.copy(
            heatingMode = heating,
            ilpModeConfirmed = current.ilpModeConfirmed || confirmed,
            defrosting = defrost,
        )
    }

    /** Laskennan puoli- ja putkiroolit seuraavat automaattista ILP:n suuntavaihtoa. */
    private fun calculationSensors(sensors: SensorSnapshot, current: MeasurementState): SensorSnapshot {
        if (!current.automaticIlpMode) return sensors
        if (!current.heatingMode) return sensors.copy(
            // P1 is the service-port channel (raw low slot); P2 is the second
            // pressure channel. Keep identities fixed and swap process roles.
            pLowBarG = sensors.pHighBarG,
            pHighBarG = sensors.pLowBarG,
            tLiquidC = null,
            tDischargeC = null,
        )
        // Lämmityksessä sisäyksikkö on lauhdutuspuoli. Jos ilma on jo
        // lauhdutuspuolen avaimissa eikä imupuolella ole ilmaa lainkaan,
        // sisäyksikön ilmaa ei vaihdeta: muuten se siirtyisi väärään rooliin.
        val condHasAir = sensors.condAirInC != null || sensors.condAirOutC != null
        val evapHasAir = sensors.evapAirInC != null || sensors.evapAirOutC != null
        val indoorAlreadyOnCondenser = condHasAir && !evapHasAir
        return sensors.copy(
            pLowBarG = sensors.pHighBarG,
            pHighBarG = sensors.pLowBarG,
            tSuctionC = null,
            tDischargeC = sensors.tSuctionC ?: sensors.tDischargeC,
            tLiquidC = sensors.tExpansionOutC,
            evapAirInC = if (indoorAlreadyOnCondenser) null else sensors.condAirInC,
            evapAirOutC = if (indoorAlreadyOnCondenser) null else sensors.condAirOutC,
            evapAirFlowM3h = if (indoorAlreadyOnCondenser) null else sensors.condAirFlowM3h,
            evapAirInHumidityPct = if (indoorAlreadyOnCondenser) null else sensors.condAirInHumidityPct,
            evapAirOutHumidityPct = if (indoorAlreadyOnCondenser) null else sensors.condAirOutHumidityPct,
            evapAirInDewPointC = if (indoorAlreadyOnCondenser) null else sensors.condAirInDewPointC,
            evapAirOutDewPointC = if (indoorAlreadyOnCondenser) null else sensors.condAirOutDewPointC,
            condAirInC = if (indoorAlreadyOnCondenser) sensors.condAirInC else sensors.evapAirInC,
            condAirOutC = if (indoorAlreadyOnCondenser) sensors.condAirOutC else sensors.evapAirOutC,
            condAirFlowM3h = if (indoorAlreadyOnCondenser) sensors.condAirFlowM3h else sensors.evapAirFlowM3h,
            condAirInHumidityPct = if (indoorAlreadyOnCondenser) sensors.condAirInHumidityPct else sensors.evapAirInHumidityPct,
            condAirOutHumidityPct = if (indoorAlreadyOnCondenser) sensors.condAirOutHumidityPct else sensors.evapAirOutHumidityPct,
            condAirInDewPointC = if (indoorAlreadyOnCondenser) sensors.condAirInDewPointC else sensors.evapAirInDewPointC,
            condAirOutDewPointC = if (indoorAlreadyOnCondenser) sensors.condAirOutDewPointC else sensors.evapAirOutDewPointC,
        )
    }

    /**
     * Asettaa vaaalta luetun painon (kg).
     *
     * @param kg paino kilogrammoina; null poistaa lukeman
     */
    fun setScaleWeight(kg: Double?) {
        _state.value = _state.value.copy(scale = _state.value.scale.copy(weightKg = kg))
    }

    /**
     * Asettaa vaakan nollapisteen (tyhjä järjestelmä).
     */
    fun setScaleZero(kg: Double?) {
        _state.value = _state.value.copy(scale = _state.value.scale.copy(zeroKg = kg))
    }

    /**
     * Kirjaa kylmäaineen lisäyksen tai talteenoton.
     *
     * @param action lisätään vai otetaan talteen
     * @param kg määrä (kg)
     * @param note vapaa muistiinpanot
     */
    fun addCharge(action: ChargeAction, kg: Double, note: String? = null) {
        if (kg <= 0.0) return
        val current = _state.value
        val entry = ChargeEntry(
            tMillis = System.currentTimeMillis(),
            action = action,
            kg = kg,
            note = note?.takeIf { it.isNotBlank() },
        )
        _state.value = current.copy(scale = current.scale.copy(entries = current.scale.entries + entry))
    }

    /** Tyhjentää kylmäaineen merkinnät. */
    fun clearCharges() {
        val current = _state.value
        _state.value = current.copy(scale = current.scale.copy(entries = emptyList()))
    }

    /** Asettaa käsin syötetyn sähkötehon (kW). */
    fun setManualPowerKw(value: Double?) {
        _state.value = _state.value.copy(manualPowerKw = value)
        recalculate()
    }

    /**
     * Asettaa käsin syötetyt sähköarvot ja laskee COP:n uudelleen.
     *
     * Tehon voi antaa suoraan (kW) tai antaa virran, jännitteen ja tehokerroin,
     * jolloin teho arvioidaan: P = U · I · cos φ. Tyhjä arvo poistaa käsinarvon.
     *
     * @param powerKw sähköteho (kW)
     * @param currentA sähkövirta (A)
     * @param voltageV jännite (V)
     * @param powerFactor tehokerroin (cos φ)
     */
    fun setManualElectrical(
        powerKw: Double?,
        currentA: Double?,
        voltageV: Double?,
        powerFactor: Double?,
    ) {
        _state.value = _state.value.copy(
            manualPowerKw = powerKw,
            manualCurrentA = currentA,
            manualVoltageV = voltageV,
            manualPowerFactor = powerFactor,
        )
        recalculate()
    }

    /** Asettaa vertailu-COP:n sähkötehon arviointiin. */
    fun setReferenceCop(value: Double) {
        _state.value = _state.value.copy(referenceCop = value.coerceIn(1.0, 10.0))
        recalculate()
    }

    /** Asettaa kompressorin (EN12900-kertoimella tai pyyhkäisytilavuudella). */
    fun setCompressor(compressor: Compressor?) {
        _state.value = _state.value.copy(compressor = compressor)
        recalculate()
    }

    /** Asettaa yleistilan pyyhkäisytilavuuden (m3/h). */
    fun setGenericDisplacement(m3PerHour: Double?) {
        _state.value = _state.value.copy(genericDisplacementM3h = m3PerHour)
        recalculate()
    }

    /** Asettaa yleistilan volumetrisen hyötysuhteen. */
    fun setVolumetricEfficiency(value: Double) {
        _state.value = _state.value.copy(genericVolumetricEfficiency = value.coerceIn(0.3, 0.98))
        recalculate()
    }

    /** Laskee COP:n uudelleen nykyisistä arvoista. */
    fun recalculate() {
        val current = _state.value
        val sensors = effectiveSensors(current)
        val sides = computeSideCapacities(sensors)
        val powerKw = effectivePowerKw(current, sensors, sides)
        _state.value = current.copy(
            cop = calculateRefrigerantCop(current, sensors),
            evapCapacityKw = sides.evapCapacityKw,
            condCapacityKw = sides.condCapacityKw,
            evapCapacityMethod = sides.evapMethod,
            condCapacityMethod = sides.condMethod,
            sideCop = AirflowCapacity.cop(sides.evapCapacityKw, powerKw),
            condSideCop = condSideCop(sides.condCapacityKw, powerKw),
        )
    }

    private fun refreshSideCop(current: MeasurementState) {
        val sensors = effectiveSensors(current)
        val sides = computeSideCapacities(sensors)
        val powerKw = effectivePowerKw(current, sensors, sides)
        _state.value = _state.value.copy(
            sideCop = AirflowCapacity.cop(sides.evapCapacityKw, powerKw),
            condSideCop = condSideCop(sides.condCapacityKw, powerKw),
        )
    }

    /**
     * Lauhdutinpuolen lämmönluovutus sähkötehoa kohden.
     *
     * Lauhdutin luovuttaa lämpöä ilmaan, joten teho on itseisarvolta
     * negatiivinen. Tässä näytetään luovutetun lämmön suuruus, jotta sitä voi
     * verrata sähkötehoon.
     */
    private fun condSideCop(condCapacityKw: Double?, powerKw: Double?): Double? {
        if (condCapacityKw == null || powerKw == null) return null
        if (powerKw <= 0.0) return null
        return kotlin.math.abs(condCapacityKw) / powerKw
    }

    /**
     * Kylmäpiirin COP entalpiamuutoksesta.
     *
     * Vaatii matala- ja korkeapaineen sekä kolme lämpötilaa.
     */
    private fun calculateRefrigerantCop(
        current: MeasurementState,
        sensors: SensorSnapshot,
    ): CopCalculator.Result? {
        // Korkeapainetta ei mitata: kylmäaineen tilaa ei voi laskea, joten
        // COP lasketaan lämpötehosta (sideCop / condSideCop).
        if (!current.highPressureMeasured) return null
        if (sensors.pLowBarG == null || sensors.pHighBarG == null ||
            sensors.tSuctionC == null || sensors.tDischargeC == null || sensors.tLiquidC == null
        ) {
            return null
        }
        return calculator.calculate(
            fluid = current.refrigerant,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
            setup = current.compressorSetup(),
            electricalPowerKw = effectivePowerKw(current, sensors, null),
        )
    }

    /**
     * Sähköteho valitun lähteen mukaan.
     *
     *  - ESP32: 3-vaiheessa kokonaisteho (kolmen vaiheen summa), 1-vaiheessa
     *    vaiheen 1 pätöteho
     *  - Testo: 1-vaiheessa mitattu vaihe sellaisenaan, 3-vaiheessa Testo mittaa
     *    yhden vaiheen ja kokonaisteho arvioidaan kolminkertaisena (vaiheet
     *    oletetaan tasapainossa, poikkeama enintään 5 %)
     *  - Manuaalinen: käsin syötetty arvo
     *  - Arvio: lämpöteho jaettuna vertailu-COP:lla
     */
    fun effectivePowerKw(
        current: MeasurementState,
        sensors: SensorSnapshot = current.sensors,
        sides: SideCapacities? = null,
    ): Double? = when (current.electricalSource) {
        ElectricalSource.Esp32,
        ElectricalSource.Shelly,
        ElectricalSource.Testo -> measuredPowerKw(current, sensors) ?: fallbackPowerKw(current)
        ElectricalSource.Manual -> manualOrProjectPowerKw(current)
        ElectricalSource.AirflowEstimate -> {
            val capacity = sides?.evapCapacityKw
            if (capacity != null && current.referenceCop > 0.0) capacity / current.referenceCop else null
        }
    }

    /**
     * Sähköteho, jota käytetään, kun mittarilta ei tule lukemaa.
     *
     * Järjestys: käyttäjän sovellukseen syöttämä teho, käyttäjän syöttämät
     * ampeerit, sitten projektin teho ja projektin ampeerit.
     * Jos kumpaakaan tehoa ei ole, teho arvioidaan ampeereista:
     * P = U · I · cos φ, jossa jännite on oletuksena 230 V (1 vaihe) tai
     * 400 V (3 vaihe).
     *
     * @param current moottorin tila
     * @return sähköteho (kW) tai null
     */
    private fun fallbackPowerKw(current: MeasurementState): Double? = manualOrProjectPowerKw(current)

    /**
     * Käsinsyötetyn ja projektin sähköarvojen yhteinen tehon lähde.
     *
     * Käyttäjän sovellukseen syöttämä arvo voittaa projektin arvon.
     *
     * @param current moottorin tila
     * @return sähköteho (kW) tai null
     */
    private fun manualOrProjectPowerKw(current: MeasurementState): Double? {
        current.manualPowerKw?.let { return it }
        estimateFromCurrent(
            current.manualCurrentA,
            current.manualVoltageV,
            current.manualPowerFactor,
            current.supplyPhase,
        )?.let { return it }
        current.projectPowerKw?.let { return it }
        return estimateFromCurrent(
            current.projectCurrentA,
            current.projectVoltageV,
            current.projectPowerFactor,
            current.supplyPhase,
        )
    }

    /**
     * Tehon arviointi ampeereista.
     *
     * Yksivaiheessa: P = U · I · cos φ (230 V).
     * Kolmivaiheessa jännite on vaiheiden välinen (400 V), jolloin
     * P = √3 · U · I · cos φ.
     *
     * @param amps sähkövirta (A)
     * @param volts jännite (V); null → vaiheen oletus
     * @param factor tehokerroin; null → kompressorin oletus
     * @param phase sähkön syöttövaihe
     * @return sähköteho (kW) tai null
     */
    private fun estimateFromCurrent(
        amps: Double?,
        volts: Double?,
        factor: Double?,
        phase: SupplyPhase,
    ): Double? {
        if (amps == null || amps <= 0.0) return null
        val voltage = volts ?: if (phase.usesThreeMeters) {
            R1_VOLTAGE_THREE_PHASE
        } else {
            R1_VOLTAGE_SINGLE_PHASE
        }
        // Kolmivaiheessa jännitteen laatu ratkaisee kertoimen:
        //  - vaiheiden välinen pääjännite (400 V): P = √3 · U · I · cos φ
        //  - vaihejännite (230 V): P = 3 · U · I · cos φ (tasapainoiset vaiheet)
        val lineVoltage = voltage >= R1_VOLTAGE_THREE_PHASE - 50.0
        val threePhase = phase.usesThreeMeters || lineVoltage
        val multiplier = when {
            !threePhase -> 1.0
            lineVoltage -> R1_THREE_PHASE_FACTOR
            else -> R1_PHASE_COUNT
        }
        return multiplier * voltage * amps * (factor ?: R1_POWER_FACTOR_DEFAULT) / 1000.0
    }

    /**
     * Anturimittauksesta tuleva sähköteho (kW).
     *
     * Vain ESP32-mittasalkun tai Teston mittaus. Käsisyötetty arvo ja
     * ilmanvirtauksesta arvioitu teho eivät ole mittauksia, joten ne eivät
     * kuulu lähetettävään näytteeseen.
     */
    fun measuredPowerKw(
        current: MeasurementState,
        sensors: SensorSnapshot = current.sensors,
    ): Double? = when (current.electricalSource) {
        // ESP32 ja Shelly mittaavat kaikki kolme vaihetta erikseen, joten
        // teho tulee mittarista itsestään. 1-vaiheisessa Shelly-mittauksessa
        // käytetään aina vaihetta C/L3, 3-vaihetilanteessa vaiheet summataan.
        ElectricalSource.Esp32,
        ElectricalSource.Shelly ->
            current.electrical?.effectivePowerKw(current.supplyPhase.usesThreeMeters, measurementChannel(current))
        ElectricalSource.Testo -> testoPhasePowerKw(current, sensors)
            ?.let { if (current.supplyPhase.usesThreeMeters) it * PHASE_BALANCE_FACTOR else it }
        ElectricalSource.Manual,
        ElectricalSource.AirflowEstimate -> null
    }

    /**
     * Onko sähköteho arvioitu yhdestä mitatusta vaiheesta (3-vaihe, Testo).
     */
    fun electricalPhaseEstimate(current: MeasurementState): Boolean =
        current.electricalSource == ElectricalSource.Testo && current.supplyPhase.usesThreeMeters

    /**
     * Teston mitattu vaiheen pätöteho (kW).
     *
     * Ensisijaisesti Teston oma tehokanava. Jos sitä ei ole, teho lasketaan
     * vaiheen arvoista: P = U · I · cos φ. Jännite ja tehokerroin otetaan
     * Testolta, ja jos niitä ei ole, käytetään ESP32-mittasalkun vaihe 1:n
     * jännitteitä ja tehokerrointa.
     */
    private fun testoPhasePowerKw(
        current: MeasurementState,
        sensors: SensorSnapshot,
    ): Double? {
        sensors.electricalPowerKw?.let { return it }
        val amps = sensors.electricalCurrentA ?: return null
        val volts = sensors.electricalVoltageV ?: current.electrical?.voltageL1 ?: return null
        val factor = sensors.electricalPowerFactor ?: current.electrical?.powerFactorL1 ?: R1_POWER_FACTOR_DEFAULT
        return volts * amps * factor / 1000.0
    }

    /** Ilma- ja vesipuolen lämpötehot. */
    data class SideCapacities(
        val evapCapacityKw: Double? = null,
        val condCapacityKw: Double? = null,
        val evapFlowM3h: Double? = null,
        val condFlowM3h: Double? = null,
        val evapMethod: String? = null,
        val condMethod: String? = null,
    )

    /**
     * Laskee höyrystin- ja lauhdutinpuolen lämpötehot.
     *
     * Ilmapuolella tarvitaan ilman nopeus (pihtimittari) ja kanavan
     * poikkipinta tai suoraan mitattu tilavirtaus. Vesipuolella tarvitaan
     * nestevirtaus ja lämpötilaero.
     *
     * Ilman lämpöteho lasketaan märän ilman entalpiasta, jos sekä sisään- että
     * ulospuolen kosteus tunnetaan. Muuten käytetään kuivan ilman ΔT-laskentaa.
     */
    private fun computeSideCapacities(
        sensors: SensorSnapshot,
    ): SideCapacities {
        // Ilman määrä on joko suoraan mitattu (VolumeFlow) tai laskettu
        // nopeudesta ja mittauskohtan poikkipinnasta (SensorMapper).
        val evapFlow = sensors.evapAirFlowM3h
        val condFlow = sensors.condAirFlowM3h

        val evap = evapCapacity(sensors, evapFlow)
        val cond = condCapacity(sensors, condFlow)

        return SideCapacities(
            evapCapacityKw = evap?.first,
            condCapacityKw = cond?.first,
            evapFlowM3h = evapFlow,
            condFlowM3h = condFlow,
            evapMethod = evap?.second,
            condMethod = cond?.second,
        )
    }

    /** Höyrystinpuolen lämpöteho ja laskentamenetelmä. */
    private fun evapCapacity(
        sensors: SensorSnapshot,
        airFlowM3h: Double?,
    ): Pair<Double, String>? {
        // Vesipuoli: nestevirtaus ja lämpötilaero.
        val waterFlow = sensors.evapWaterFlowLpm
        if (waterFlow != null) {
            val deltaT = deltaT(sensors.evapInC, sensors.evapOutC)
            if (deltaT != null) {
                return AirflowCapacity.waterCapacityKw(waterFlow, deltaT) to METHOD_WATER
            }
        }
        // Ilmapuoli: ilmanvirtaus ja ilman lämpötilaero.
        if (airFlowM3h != null) {
            val deltaT = deltaT(sensors.evapAirInC, sensors.evapAirOutC)
            if (deltaT != null) {
                val moist = AirflowCapacity.moistAirCapacityKw(
                    flowM3h = airFlowM3h,
                    tInC = sensors.evapAirInC!!,
                    rhInPct = sensors.evapAirInHumidityPct,
                    tOutC = sensors.evapAirOutC!!,
                    rhOutPct = sensors.evapAirOutHumidityPct,
                )
                if (moist != null) return moist to METHOD_MOIST_AIR
                return AirflowCapacity.airCapacityKw(airFlowM3h, deltaT) to METHOD_DRY_AIR
            }
        }
        return null
    }

    /** Lauhdutinpuolen lämpöteho ja laskentamenetelmä. */
    private fun condCapacity(
        sensors: SensorSnapshot,
        airFlowM3h: Double?,
    ): Pair<Double, String>? {
        val waterFlow = sensors.condWaterFlowLpm
        if (waterFlow != null) {
            val deltaT = deltaT(sensors.condInC, sensors.condOutC)
            if (deltaT != null) {
                return AirflowCapacity.waterCapacityKw(waterFlow, deltaT) to METHOD_WATER
            }
        }
        if (airFlowM3h != null) {
            val deltaT = deltaT(sensors.condAirInC, sensors.condAirOutC)
            if (deltaT != null) {
                val moist = AirflowCapacity.moistAirCapacityKw(
                    flowM3h = airFlowM3h,
                    tInC = sensors.condAirInC!!,
                    rhInPct = sensors.condAirInHumidityPct,
                    tOutC = sensors.condAirOutC!!,
                    rhOutPct = sensors.condAirOutHumidityPct,
                )
                if (moist != null) return moist to METHOD_MOIST_AIR
                return AirflowCapacity.airCapacityKw(airFlowM3h, deltaT) to METHOD_DRY_AIR
            }
        }
        return null
    }

    /** Lämpötilaero (K) kahden lämpötilan välillä. */
    private fun deltaT(inC: Double?, outC: Double?): Double? {
        if (inC == null || outC == null) return null
        return inC - outC
    }

    private fun MeasurementState.compressorSetup() = CopCalculator.CompressorSetup(
        compressor = compressor,
        genericDisplacementM3h = genericDisplacementM3h,
        genericVolumetricEfficiency = genericVolumetricEfficiency,
    )

    fun setRunning(running: Boolean) {
        _state.value = _state.value.copy(running = running)
    }

    /**
     * Lisää mittauksen historiaan pisteen nykyisestä tilasta.
     *
     * Piste lisätään vain mittauksen ollessa käynnissä ja enintään kerran
     * [HISTORY_INTERVAL_MS] välein. Turhia pisteitä ei synny: jos mitään arvoa
     * ei ole muuttunut, uusi piste lisätään vasta [HISTORY_IDLE_MAX_MS]
     * kuluttua.
     *
     * @param nowMillis pisteen ajankohta
     */
    fun recordHistoryPoint(nowMillis: Long = clock()) {
        if (!_state.value.running) return
        if (nowMillis - lastHistoryAtMillis < HISTORY_INTERVAL_MS) return

        val state = _state.value
        val sensors = state.sensors
        // Sähköteho watteina: sama luku kuin bc-smartappiin lähetetään.
        val electricalKw = state.cop?.electricalPowerKw
            ?: state.electrical?.effectivePowerKw(state.supplyPhase.usesThreeMeters)
        val point = HistoryPoint(
            tMillis = nowMillis,
            cop = state.cop?.cop,
            coolingKw = state.evapCapacityKw ?: state.cop?.coolingCapacityKw,
            heatingKw = state.condCapacityKw,
            electricalKw = electricalKw,
            electricalW = electricalKw?.times(1000.0),
            electricalCurrentA = state.electrical?.currentL1,
            electricalVoltageV = state.electrical?.voltageL1,
            electricalPowerFactor = state.electrical?.powerFactorL1,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            vacuumBarG = sensors.vacuumBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
            tCoilC = sensors.tCoilC,
            ilpIndoorCoilStartC = sensors.ilpIndoorCoilStartC,
            ilpIndoorCoilEndC = sensors.ilpIndoorCoilEndC,
            ilpOutdoorAmbientC = sensors.ilpOutdoorAmbientC,
            tExpansionOutC = sensors.tExpansionOutC,
            evapCoilC = sensors.evapCoilC,
            condCoilC = sensors.condCoilC,
            evapInC = sensors.evapInC,
            evapOutC = sensors.evapOutC,
            evapAirInC = sensors.evapAirInC,
            evapAirOutC = sensors.evapAirOutC,
            evapAirHumidityInPct = sensors.evapAirInHumidityPct,
            evapAirHumidityOutPct = sensors.evapAirOutHumidityPct,
            condInC = sensors.condInC,
            condOutC = sensors.condOutC,
            condAirInC = sensors.condAirInC,
            condAirOutC = sensors.condAirOutC,
            condAirHumidityInPct = sensors.condAirInHumidityPct,
            condAirHumidityOutPct = sensors.condAirOutHumidityPct,
        )

        val previous = history.latest
        val unchanged = previous != null && previous.sameValues(point)
        if (unchanged && nowMillis - (previous?.tMillis ?: 0L) < HISTORY_IDLE_MAX_MS) {
            lastHistoryAtMillis = nowMillis
            return
        }

        history.add(point)
        lastHistoryAtMillis = nowMillis
    }

    fun setError(message: String?) {
        _state.value = _state.value.copy(error = message)
    }

    fun setPendingUpload(count: Int) {
        _state.value = _state.value.copy(pendingUpload = count)
    }

    /**
     * Muodostaa näytteen nykyisistä arvoista.
     *
     * Näyte muodostetaan aina, myös vajain anturitiedoin. Puuttuvat
     * kylmäpiirin arvot merkitään nulliksi. COP-laskenta jää pois, kun
     * sen vaatimat anturit puuttuvat.
     */
    fun buildSample(recordedAtMillis: Long = System.currentTimeMillis()): Sample {
        val current = _state.value
        val sensors = current.sensors
        val refrigerant = RefrigerantSample(
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
        )
        val electrical = current.electrical?.let {
            ElectricalSample(
                powerKw = it.powerKw,
                voltageL1 = it.voltageL1,
                voltageL2 = it.voltageL2,
                voltageL3 = it.voltageL3,
                currentL1 = it.currentL1,
                currentL2 = it.currentL2,
                currentL3 = it.currentL3,
                powerFactorL1 = it.powerFactorL1,
                powerFactorL2 = it.powerFactorL2,
                powerFactorL3 = it.powerFactorL3,
                totalPowerKw = it.totalPowerKw,
            )
        }
        val calculated = current.cop?.let {
            CalculatedSample(
                coolingCapacityKw = it.coolingCapacityKw,
                cop = it.cop,
                superheatK = it.superheatK,
                subcoolingK = it.subcoolingK,
                massFlowKgS = it.massFlowKgS,
                evapCapacityKw = current.evapCapacityKw,
                condCapacityKw = current.condCapacityKw,
                sideCop = current.sideCop,
            )
        }
        return Sample(
            recordedAt = Timestamps.iso(recordedAtMillis),
            refrigerant = refrigerant,
            electrical = electrical,
            calculated = calculated,
            charge = current.scale.takeIf { it.hasData }?.let {
                ChargeSample(
                    scaleKg = it.weightKg,
                    netKg = it.netKg,
                    addedKg = it.addedKg,
                    recoveredKg = it.recoveredKg,
                )
            },
            flags = buildFlags(current),
        )
    }

    /** Varoitusmerkit välitettäväksi pilveen. */
    private fun buildFlags(state: MeasurementState): List<String> {
        val flags = mutableListOf<String>()
        val cop = state.cop ?: return flags
        cop.warnings.forEach { warning ->
            when {
                warning.contains("ylikuuma") -> flags += "low_superheat"
                warning.contains("alijäähdytystä") -> flags += "no_subcooling"
                warning.contains("taulukon alueen") -> flags += "pressure_out_of_range"
            }
        }
        val copValue = cop.cop
        if (copValue != null && copValue < 2.0) flags += "low_cop"
        return flags.distinct()
    }
}
