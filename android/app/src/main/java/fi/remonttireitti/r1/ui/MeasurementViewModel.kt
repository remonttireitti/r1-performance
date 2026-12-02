package fi.remonttireitti.r1.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.remonttireitti.r1.BuildConfig
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
import fi.remonttireitti.r1.cop.RefrigerantTables
import fi.remonttireitti.r1.store.DeviceStore
import fi.remonttireitti.r1.data.AlreadyRegisteredException
import fi.remonttireitti.r1.data.OfflineReadingQueue
import fi.remonttireitti.r1.data.R1PayloadMapper
import fi.remonttireitti.r1.data.R1Customer
import fi.remonttireitti.r1.data.RecordingSessionGuard
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.data.R1Reading
import fi.remonttireitti.r1.data.R1SideType
import fi.remonttireitti.r1.data.SendRetryPolicy
import fi.remonttireitti.r1.data.SessionManager
import fi.remonttireitti.r1.data.SessionState
import fi.remonttireitti.r1.data.SupabaseClient
import fi.remonttireitti.r1.data.SupabaseErrorKind
import fi.remonttireitti.r1.data.SupabaseException
import fi.remonttireitti.r1.data.measuresHighPressure
import fi.remonttireitti.r1.data.supportsHeatingMode
import fi.remonttireitti.r1.device.DeviceIdentity
import fi.remonttireitti.r1.measurement.AirDuct
import fi.remonttireitti.r1.measurement.Assessment
import fi.remonttireitti.r1.measurement.AssessmentEngine
import fi.remonttireitti.r1.measurement.AssessmentLevel
import fi.remonttireitti.r1.measurement.AssessmentInput
import fi.remonttireitti.r1.measurement.ChargeAction
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.IlpOperatingMode
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.measurement.MeasurementEngine
import fi.remonttireitti.r1.measurement.MeasurementPlan
import fi.remonttireitti.r1.measurement.PerformanceAnalysis
import fi.remonttireitti.r1.measurement.PressureTest
import fi.remonttireitti.r1.measurement.PressureRelay
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.measurement.PressureSource
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProbeRoles
import fi.remonttireitti.r1.measurement.R1_VOLTAGE_SINGLE_PHASE
import fi.remonttireitti.r1.measurement.R1_VOLTAGE_THREE_PHASE
import fi.remonttireitti.r1.measurement.ScaleState
import fi.remonttireitti.r1.measurement.SensorMapper
import fi.remonttireitti.r1.measurement.SensorLinkStatus
import fi.remonttireitti.r1.measurement.SensorLinkTracker
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SensorStatus
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import fi.remonttireitti.r1.measurement.hasData
import fi.remonttireitti.r1.measurement.parseMeasurementPlan
import fi.remonttireitti.r1.measurement.partialUploadHint
import fi.remonttireitti.r1.measurement.projectManualValues
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.power.Esp32Protocol
import fi.remonttireitti.r1.power.PowerMeterUdpClient
import fi.remonttireitti.r1.power.ShellyClient
import fi.remonttireitti.r1.report.ReportCalculator
import fi.remonttireitti.r1.report.ReportConfig
import fi.remonttireitti.r1.report.ReportKind
import fi.remonttireitti.r1.report.ReportPoint
import fi.remonttireitti.r1.report.ReportResult
import fi.remonttireitti.r1.report.ReportStore
import fi.remonttireitti.r1.report.ServiceReport
import fi.remonttireitti.r1.service.KeepAliveStatus
import fi.remonttireitti.r1.service.MeasurementKeepAliveService
import fi.remonttireitti.r1.service.StartupRecovery
import fi.remonttireitti.r1.service.StartupSituation
import fi.remonttireitti.r1.testo.TestoHttpClient
import fi.remonttireitti.r1.testo.TestoCandidate
import fi.remonttireitti.r1.testo.TestoConnectionState
import fi.remonttireitti.r1.testo.TestoLiveParser
import fi.remonttireitti.r1.ui.theme.ThemeMode
import fi.remonttireitti.r1.update.AppUpdateClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import fi.remonttireitti.r1.update.AppUpdateInfo
import fi.remonttireitti.r1.update.AppVersion
import fi.remonttireitti.r1.update.UpdateInfoSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID

/**
 * Palveluraportin (tyhjennys / tiiveyskoe) käyttöliittymän tila.
 */
data class ReportUiState(
    /** Raportin tyyppi. */
    val kind: ReportKind = ReportKind.Evacuation,
    /** Onko mittaus käynnissä. */
    val recording: Boolean = false,
    /** Mittauksen aloitusaika. */
    val startedAtMillis: Long? = null,
    /** Mittauspisteet. */
    val points: List<ReportPoint> = emptyList(),
    /** Viimeisin tulos. */
    val result: ReportResult? = null,
    /** Tallennetut raportit. */
    val saved: List<ServiceReport> = emptyList(),
    /** Rajat ja tiedot. */
    val config: ReportConfig = ReportConfig(),
    /** Käytössä oleva painekanava. */
    val sourceKey: String? = null,
    /** Viimeksi tallennetun raportin polku. */
    val lastSavedPath: String? = null,
)

/** Käyttöliittymän tila. */
data class AppState(
    val loading: Boolean = true,
    val loggedIn: Boolean = false,
    val userEmail: String? = null,

    /**
     * Kirjautumisnäkymän viesti.
     *
     * Erillinen Testo Smart -yhteyden virheistä, jotta istuntoviesti ei
     * katoa näkyvistä datan tullessa.
     */
    val sessionMessage: String? = null,

    /**
     * Käytettävä teema.
     *
     * Vaalea on oletus, koska tabletti on tarkoitettu kirkkaaseen työtilaan;
     * tumman voi valita asetusnäkymästä.
     */
    val themeMode: ThemeMode = ThemeMode.LIGHT,

    /** Testo Smart -yhteyden tila. */
    val testoConnected: Boolean = false,
    val testoHost: String? = null,
    val testoProbes: List<TestoLiveParser.ProbeChannel> = emptyList(),

    /**
     * Testo Smart -yhteyden tilan kuvaus.
     *
     * Esimerkiksi "Yhdetetty · data 3 s sitten" tai
     * "Ei yhteyttä · viimeisin data 40 s sitten".
     */
    val testoStatusText: String = "Ei yhteyttä",

    /** Mistä kanavasta data tuli (HTTP / broadcast). */
    val testoTransport: String? = null,

    /** Testo Smart -sovelluksen versio. */
    val testoAppVersion: String? = null,

    /** Miten palvelimen osoite on saatu. */
    val testoSource: String = "Ei yhteyttä",

    /** Käsin annettu IP-osoite. */
    val testoManualHost: String? = null,
    /**
     * Lähiverkosta löydetyt Testo Smart -sovellukset.
     *
     * Jos listassa on useita sovelluksia, käyttäjä valitsee oikean: samassa
     * lähiverkossa voi olla kaksi Testo Smart -sovellusta, ja väärästä
     * päästä otetut arvot eivät kuulu mittaukseen.
     */
    val testoCandidates: List<TestoCandidate> = emptyList(),
    /** Onko lähiverkon skannaus käynnissä. */
    val testoScanning: Boolean = false,

    /** Testo Smart -yhteyden virhe. */
    val testoError: String? = null,

    /** Anturikanavien yhteyden laatu (ikä, katkot, vakaus). */
    val channelQuality: Map<String, SensorLinkStatus> = emptyMap(),

    /** ESP32-mittasalkun yhteyden tila. */
    val powerConnected: Boolean = false,

    /** Painelukeman lähde, kun Testo-paineanturi on paikallaan. */
    val pressureSource: PressureSource = PressureSource.Testo,

    /** ESP32-paineanturi on lähettänyt tuoreen paketin. */
    val espPressureConnected: Boolean = false,

    /** Viimeisin ESP32-painelukema. */
    val espPressure: Esp32Protocol.Esp32Pressure? = null,

    /** Matalapaineen lähde mittaritaulussa: Testo tai ESP32. */
    val lowPressureSource: String = "",

    /** Korkeapaineen lähde mittaritaulussa: Testo tai ESP32. */
    val highPressureSource: String = "",

    /** Imuputken lämpötilan lähde mittaritaulussa: Testo tai ESP32. */
    val suctionTempSource: String = "",

    /** Kuumakaasun lämpötilan lähde mittaritaulussa. */
    val dischargeTempSource: String = "",

    /** Paisuntaventtiilin jälkeisen lämpötilan lähde mittaritaulussa. */
    val expansionTempSource: String = "",

    /** Nesteputken lämpötilan lähde mittaritaulussa. */
    val liquidTempSource: String = "",

    /** Höyrystimen väliaine sisään -lämpötilan lähde. */
    val evapInTempSource: String = "",

    /** Höyrystimen väliaine ulos -lämpötilan lähde. */
    val evapOutTempSource: String = "",

    /** Lauhduttimen väliaine sisään -lämpötilan lähde. */
    val condInTempSource: String = "",

    /** Lauhduttimen väliaine ulos -lämpötilan lähde. */
    val condOutTempSource: String = "",

    /** Ilmanpainenollaus on kesken. */
    val espZeroing: Boolean = false,

    /** Nollauksen tulos. Tyhjä, kun viimeisin yritys onnistui tai sitä ei ole tehty. */
    val espZeroMessage: String? = null,

    /** Anturikanavien roolit (avain: `sarja#kanava`). */
    val channelRoles: Map<String, ProbeRole> = emptyMap(),

    /**
     * Anturikanavien mittauspaikat (avain: `sarja#kanava`, arvo: paikan tunnus).
     *
     * Monipisteisessä kokoonpanossa käyttäjä valitsee kanavalle paikan,
     * joka määrää arvon mittausavaimen.
     */
    val channelSlots: Map<String, String> = emptyMap(),

    /** Ilmanvirtauksen mittauskohtien tiedot (avain: `sarja#kanava`). */
    val airDucts: Map<String, AirDuct> = emptyMap(),

    /** R1-laitteen tyyppi (ilma-vesi / vesi-vesi). */
    val deviceType: DeviceType = DeviceType.AirToWater,

    /** Kompressorin sähkösyöttö: 1 vaihe tai 3 vaihe. */
    val supplyPhase: SupplyPhase = SupplyPhase.ThreePhase,

    /** Sähkötehon lähde. */
    val electricalSource: ElectricalSource = ElectricalSource.Esp32,

    /**
     * Shelly-mittarin osoite lähiverkossa.
     *
     * Tyhjä arvo tarkoittaa, ettei osoitetta ole asetettu.
     */
    val shellyHost: String = "",

    /** Lähiverkko, josta Shelly-mittareita etsitään (verkon alkuosa). */
    val shellySubnet: String = "192.168.50",

    /** Skannauksessa löytyneet Shelly-mittarit. */
    val shellyHosts: List<String> = emptyList(),

    /** Skannauksen tila käyttöliittymää varten. */
    val shellyScanStatus: String = "",

    /** Onko Shelly-mittari yhteydessä. */
    val shellyConnected: Boolean = false,

    /** Sähköasetusten viimeisin tulos (virhe tai onnistuminen). */
    val electricalMessage: String? = null,

    /** Projektiasetusten viimeisin tulos (virhe tai onnistuminen). */
    val projectMessage: String? = null,

    /**
     * Mitataanko lämmitystoimintoa.
     *
     * ILP:ssä (ilma-ilmalämpöpumppu) lämmityksessä lämpöteho mitataan
     * lauhduttimen puolelta.
     */
    val heatingMode: Boolean = false,
    val defrosting: Boolean = false,

    /**
     * Onko ILP:n toimintila valittu käsin projektin asetuksista.
     *
     * Käsin valittu tila voittaa automaattisen tunnistuksen. null = tila
     * tunnistetaan automaattisesti.
     */
    val ilpManualMode: Boolean? = null,

    /**
     * Onko ILP:n toimintila varmistettu.
     *
     * Automaattisessa tunnistuksessa tila varmistuu, kun kylmäaineen
     * lämpötilat tai ilman lämpötilaero sanovat saman kuin nykyinen tila, tai
     * kun tila on vaihdettu kahden yhtäpitävän lukeman jälkeen. Epäselvässä
     * tilassa johdettuja arvoja ei näytetä.
     */
    val ilpModeConfirmed: Boolean = false,

    /**
     * Sähkömittarin mittauskanava.
     *
     * 1-vaihetilanteessa kanava valitsee, minkä vaiheen lukemaa käytetään.
     */
    val electricalChannel: Int = 3,

    /** Onko tallennusjakso käynnissä. */
    val recordingActive: Boolean = false,

    /** Käynnissä olevan tallennusjakson tunnus. */
    val recordingSessionId: String? = null,

    /**
     * Milloin tallennusjakso aloitettiin.
     *
     * Etusivulla näytetään kulunut aika kuten mittaussovelluksissa.
     */
    val recordingStartedAt: Instant? = null,

    /** Tallennuksen virhe käyttöliittymää varten. */
    val recordingError: String? = null,

    /** Käsin syötetty sähköteho (kW). */
    val manualPowerKw: Double? = null,

    /** Käsin syötetty sähkövirta (A). */
    val manualCurrentA: Double? = null,

    /** Käsin syötetty jännite (V). */
    val manualVoltageV: Double? = null,

    /** Käsin syötetty tehokerroin (cos φ). */
    val manualPowerFactor: Double? = null,

    /** Laskennassa käytettävä sähköteho (kW): mitattu tai käsinsyötetty. */
    val effectivePowerKw: Double? = null,

    /**
     * Viimeisin Shelly- tai ESP32-lukema.
     *
     * Sama olio, josta kokonaisteho ja vaiheet lähtevät bc-smartappiin.
     * Näyttö lukee sen. Laskentaa ja payloadia ei muuteta.
     */
    val electrical: ThreePhaseElectrical? = null,

    /** Vertailu-COP sähkötehon arviointiin. */
    val referenceCop: Double = MeasurementStateDefaults.REFERENCE_COP,

    /** Kylmäaine: vaaka ja lisäykset. */
    val scale: ScaleState = ScaleState(),

    /** Kylmäaine. */
    val refrigerant: String = "R410A",

    /** Asiakkaat, joille käyttäjä voi kirjoittaa raportteja. */
    val customers: List<R1Customer> = emptyList(),

    /** Mittausprojektit (web-käyttöliittymässä luodut). */
    val projects: List<R1Project> = emptyList(),

    /**
     * Kompressorikatalogin tiedot (mallin tunnus -> kompressori).
     *
     * Katalogi on verkkokäyttöliittymän tietokannassa. Tabletilla ei valita
     * kompressoria, vaan käytetään projektin valitsemaa mallia.
     */
    val compressors: Map<String, fi.remonttireitti.r1.compressor.Compressor> = emptyMap(),

    /** Valittu mittausprojekti, johon näytteet tallennetaan. */
    val projectId: String? = null,

    /** Projektien haun virhe. */
    val projectError: String? = null,

    /** Projektivalitsin hakee listaa. Taustahaku ei sytytä tätä. */
    val projectsLoading: Boolean = false,

    /** Laitteen laajuus (yrityskohtainen / käyttäjäkohtainen). */
    val deviceScope: String = "",

    /** Alareunan kello. */
    val clockText: String = "",

    /**
     * Palvelimella julkaistu uudempi versio.
     *
     * Null, jos uusempaa versiota ei ole saatavilla tai sitä ei ole
     * tarkistettu.
     */
    val updateAvailable: AppUpdateInfo? = null,

    /**
     * Päivityksen tarkistuksen tulos käyttöliittymää varten.
     *
     * Automaattinen tarkistus ei täytä tätä virhetilanteessa, jotta
     * verkkohäiriö ei näkyisi käyttäjälle.
     */
    val updateCheckMessage: String? = null,

    /** Arvio ja diagnoosi (sama logiikka kuin PC-sovelluksessa). */
    val assessments: List<Assessment> = emptyList(),

    /**
     * Arvion lähde käyttöliittymää varten.
     *
     * Analyysi lasketaan palvelimella samalla koodilla kuin
     * verkkokäyttöliittymässä. Jos palvelin ei ole tavoitettavissa, näytetään
     * tabletin oma pikakartoitus ja sanotaan se ääneen.
     */
    val assessmentSource: String = "",

    /**
     * Mittauksen luotettavuuden analyysit.
     *
     * Lähestymislämpötilat, energiatasapainon poikkeama ja kylmäaineen
     * vajaus- tai ylitäyttötila.
     */
    val analysis: PerformanceAnalysis.Result = PerformanceAnalysis.Result(),

    /** Aktiivisen mittauksen tila. */
    val measuring: Boolean = false,
    val sensors: SensorSnapshot = SensorSnapshot(),

    /** Käsin syötetyt arvot (mittauspisteittäin). */
    val manualSensors: SensorSnapshot = SensorSnapshot(),

    /** Projektin käsinsyötetyt arvot (mittauspisteittäin). */
    val projectSensors: SensorSnapshot = SensorSnapshot(),

    /** Anturien ja käsinarvojen yhdistelmä: mitä laskennassa käytetään. */
    val effectiveSensors: SensorSnapshot = SensorSnapshot(),
    val cop: CopCalculator.Result? = null,

    /** Mittauksen historia (kaavio). */
    val history: List<HistoryPoint> = emptyList(),

    /** Höyrystinpuolen lämpöteho (ilma- tai vesipuoli), kW. */
    val evapCapacityKw: Double? = null,

    /** Lauhdutinpuolen lämpöteho, kW. */
    val condCapacityKw: Double? = null,

    /** Höyrystinpuolen tehon laskentamenetelmä (esim. "märä ilma (entalpia)"). */
    val evapCapacityMethod: String? = null,

    /** Lauhdutinpuolen tehon laskentamenetelmä. */
    val condCapacityMethod: String? = null,

    /** COP ilma-/vesipuolen lämpötehosta. */
    val sideCop: Double? = null,

    /** Lauhdutinpuolen lämmönluovutus sähkötehoa kohden. */
    val condSideCop: Double? = null,

    val pendingUpload: Int = 0,
    val lastSyncAt: Instant? = null,
    val syncError: String? = null,

    /**
     * Tilanne, kun mittaus lähtee vajain tiedoin.
     *
     * Ei ole virhe: näyte lähtee silti. Kertoo, mitkä anturit puuttuvat
     * COP-laskennasta.
     */
    val uploadHint: String? = null,

    /** Onko laite rekisteröity bc-smartappiin (device_key tallennettu). */
    val deviceRegistered: Boolean = false,

    /** Laitteen rekisteröinnin virhe (näytetään käyttäjälle). */
    val deviceError: String? = null,

    /** Onko yhteys bc-smartappiin (pilvipalvelu tavoitettavissa). */
    val cloudConnected: Boolean = false,

    /** Milloin laite viimeksi ilmoitti olevansa käynnissä (sydänmentys). */
    val lastHeartbeatAt: Instant? = null,

    /** Sydämentyksen virhe (näytetään käyttäjälle). */
    val heartbeatError: String? = null,

    /** Laitteen tunnukset (näytetään käyttöliittymässä). */
    val hardwareId: String = "",
    val deviceName: String = "",

    /**
     * Viimeisin onnistunut pilvilähetys (epoch millisekunteina).
     *
     * Tätä käytetään sanomaan, jakaako laite tietoja juuri nyt.
     */
    val lastShareAt: Long = 0L,

    /** Kertoo, jakaako laite tietoja juuri nyt. */
    val shareStatusText: String = "Ei jaa tietoja",

    /** Palveluraportin tila. */
    val report: ReportUiState = ReportUiState(),
) {
    /** Onko antureista saatu lukemia. */
    val hasSensorData: Boolean get() = sensors.hasData

    /**
     * Aktiivisen projektin mittauskokoonpano.
     *
     * Null, kun kokoonpanoa ei ole määritelty: silloin tabletti toimii
     * vanhalla tavalla ja sidonta perustuu anturin rooliin.
     */
    val measurementPlan: MeasurementPlan?
        get() = projects.firstOrNull { it.id == projectId }
            ?.let { parseMeasurementPlan(it.measurementSetup) }

    /**
     * Vaiheen oletusjännite (V).
     *
     * 1-vaiheessa 230 V, 3-vaiheessa 400 V. Käytetään sähkötehon
     * arvioinnissa ampeereista.
     */
    val defaultVoltage: Double
        get() = if (supplyPhase.usesThreeMeters) R1_VOLTAGE_THREE_PHASE else R1_VOLTAGE_SINGLE_PHASE
}

/** Oletusarvot, joita sekä ViewModel että käyttöliittymä käyttävät. */
object MeasurementStateDefaults {
    /** Vertailu-COP sähkötehon arviointiin. */
    const val REFERENCE_COP = 3.0
}

/**
 * Tablet-sovelluksen ydinlogiikka.
 *
 * ## Tietovirrat
 *
 * ```
 * Testo Smart (HTTP :54000) ──┐
 *   (samalla laitteella:      ├──> COP-laskenta ──> bc-smartapp (Supabase)
 *    127.0.0.1 tai löydetty)  │
 * ESP32-mittasalkku (UDP) ────┘
 * ```
 *
 * Testo Smart -sovellus pyörii yleensä **samalla tabletilla** kuin R1
 * Mittari, jolloin anturien arvot luetaan osoitteesta `127.0.0.1:54000`.
 * Jos Testo Smart pyörii toisella laitteella, sen IP-osoite löytyy
 * discovery-broadcastista tai käsin annettuna. Tabletti ei tarvitse
 * BLE-yhteyksiä eikä Testo Smart -sovellusta. Sähkömittaus tulee ESP32:lta
 * UDP:lla 4G-modeemin WiFi-verkosta. Laskettu COP synkronoidaan
 * bc-smartappiin, jossa yritys näkee mittaukset laitekohtaisesti.
 */
class MeasurementViewModel(
    private val context: Context,
    private val deviceStore: DeviceStore,
    private val supabase: SupabaseClient,
    private val deviceIdentity: DeviceIdentity,
    /**
     * Päivitystiedon lähde.
     *
     * Oletuksena haetaan tiedot verkkosivulta. Rajapinnan avulla lähde
     * voidaan vaihtaa testissä omaksi toteutukseksi.
     */
    private val updateSource: UpdateInfoSource = AppUpdateClient(),
) : ViewModel() {

    private val _state = MutableStateFlow(
        AppState(
            hardwareId = deviceIdentity.hardwareId,
            deviceName = deviceIdentity.displayName,
            // Jonossa olevat näytteet näytetään heti: ne lähetetään, kun
            // yhteys palvelimeen palautuu.
            pendingUpload = 0,
        ),
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    /**
     * Testo Smart -sovelluksen HTTP-asiakas.
     *
     * Osoite tallennetaan heti löydettäessä, koska Testo Smart ei lähetä
     * discovery-broadcastia mittauksen aikana.
     */
    val testo = TestoHttpClient(context) { host ->
        viewModelScope.launch { deviceStore.saveLastTestoHost(host) }
    }

    /** ESP32-mittasalkun UDP-asiakas. Sama socket kuulee myös paineanturit. */
    val powerMeter = PowerMeterUdpClient()

    /** Viimeisin Testo-lukema ennen ESP32-paineiden yhdistämistä. */
    private var lastTestoSnapshot = SensorSnapshot()

    /** Viimeisin ESP32-painelukema, myös vanhentuneena. */
    private var lastEspPressure: Esp32Protocol.Esp32Pressure? = null

    /** Shelly EM3 / Pro 3EM -mittarin lähiverkko-asiakas. */
    private val shelly = ShellyClient()

    /** Shelly-mittarin lukemisen taustatyö. */
    private var shellyJob: Job? = null

    /** Palveluraporttien tallennus. */
    private val reportStore = ReportStore(context)

    /**
     * Offline-lähetysjono: näytteet säilyvät levyllä, kun pilvi ei ole
     * tavoitettavissa, ja lähetetään heti yhteyden palautuessa.
     */
    private val offlineQueue = OfflineReadingQueue(context)
    /** Viimeisin live-lähetys (tallennusjakson ulkopuolella). */
    private var lastLiveAt = 0L

    private val properties: RefrigerantProperties by lazy {
        RefrigerantProperties(RefrigerantTableLoader.load(context))
    }

    /** Mittausmoottori (laskenta ja näytteen muodostus). */
    val engine = MeasurementEngine(CopCalculator(properties))

    /** Estää päällekkäiset projektihaut. */
    private val projectSync = Mutex()

    /** Etualan kahden minuutin projektihaku. */
    private var foregroundProjectJob: Job? = null

    private var syncJob: Job? = null
    private var sendJob: Job? = null
    private val sendLock = Mutex()
    private var sensorJob: Job? = null
    private var historyJob: Job? = null
    private var statusJob: Job? = null

    /** Automaattisen päivityksen tarkistuksen ajoitus. */
    private var updateCheckJob: Job? = null

    /** Tallennusjakson palautuksen uusintayritys, jos pilvi ei ollut tavoitettavissa. */
    private var restoreRetryJob: Job? = null

    /** Sydänmentys: pitää laitteen yhteydessä myös ilman mittausta. */
    private var heartbeatJob: Job? = null

    /**
     * Analyysin haku palvelimelta.
     *
     * Analyysi lasketaan palvelimella samalla koodilla kuin
     * verkkokäyttöliittymässä, jossa on kompressorikatalogi ja kylmäaineen
     * fyysiset ominaisuudet. Tabletti näyttää saman havainnon kuin raportti.
     */
    private var assessmentJob: Job? = null

    /** Palvelimen laskemat havainnot. */
    private var serverAssessments: List<Assessment> = emptyList()

    /** Palvelimen analyysin virhe, jos sellainen on syntynyt. */
    private var assessmentError: String? = null

    /** Testo Smart -yhteyden tila (viimeisin data ja katkokset). */
    private val testoConnection = TestoConnectionState()

    /** Anturikanavien lukemien ikä ja katkot. */
    private val sensorLinks = SensorLinkTracker()

    // ---------------------------------------------------------------- sessio

    /**
     * Istunnon hallinta.
     *
     * Uusii vanhentuneen access tokenin ja tallentaa uudet tunnukset.
     */
    private val sessionManager = SessionManager(
        store = deviceStore,
        refreshSession = { refreshToken -> supabase.refreshSession(refreshToken) },
        registerDevice = { accessToken, companyId ->
            supabase.ensureDeviceRegistered(accessToken, companyId, deviceIdentity.displayName)
        },
    )

    /**
     * Palauttaa tallennetun istunnon käynnistyksessä.
     *
     * Tallennetut tunnukset uudistetaan ensin refresh tokenilla. Onnistuessa
     * käyttäjä näkee sovelluksen heti eikä kirjautumista tarvita uudelleen.
     * Hylätyt tunnukset johtavat kirjautumisnäkymään selkeällä viestillä.
     * Verkkohäiriö ei kirjaa käyttäjää ulos - vain synkki jää tauolle.
     */
    private suspend fun restoreSession() {
        when (val state = sessionManager.restore()) {
            is SessionState.Anonymous -> {
                _state.value = _state.value.copy(loggedIn = false, loading = false)
            }
            is SessionState.Active -> {
                val email = deviceStore.currentEmail()
                _state.value = _state.value.copy(
                    loggedIn = true,
                    userEmail = email,
                    sessionMessage = null,
                )
                // Laitteen rekisteröinti: laite rekisteröidään tälle
                // käyttäjälle vain kerran kirjautumista kohti, jotta avainta
                // ei kierretä turhaan. Yritys on valinnainen.
                val profile = supabase.fetchProfile(state.accessToken).getOrNull()
                ensureDeviceRegistered(state.accessToken, profile?.companyId)
            }
            is SessionState.Rejected -> {
                // Tunnukset on hylätty: käyttäjän pitää kirjautua uudelleen.
                deviceStore.clearAuth()
                _state.value = _state.value.copy(
                    loggedIn = false,
                    loading = false,
                    sessionMessage = state.message,
                )
            }
            is SessionState.Unreachable -> {
                // Pilvi ei ole tavoitettavissa: kirjautuminen säilyy ja
                // mittaus jatkuu. Synkki alkaa kun yhteys palaa.
                val email = deviceStore.currentEmail()
                _state.value = _state.value.copy(
                    loggedIn = true,
                    userEmail = email,
                    deviceRegistered = !deviceStore.deviceKey().isNullOrBlank(),
                    cloudConnected = false,
                    syncError = state.message,
                    loading = false,
                )
            }
        }

        // Sydänmentys pitää laitteen näkyvissä verkko-UI:ssa, ja live-lähetys
        // tuo verkkosivun trendit suoraan antureista.
        startHeartbeatLoop()
        autoStartLiveTracking()
    }

    /**
     * Käynnistää live-seurannan, jos laite on rekisteröity.
     *
     * Trendit verkkosivulla tulevat suoraan laitteesta, joten lähetys ei
     * riippu siitä, onko käyttäjä ehtinyt painaa "Aloita mittaus".
     */
    private suspend fun autoStartLiveTracking() {
        if (!_state.value.loggedIn) return
        if (deviceStore.deviceKey().isNullOrBlank()) return
        if (_state.value.measuring) return
        startMeasurement()
    }

    /**
     * Kirjautuu bc-smartappiin ja rekisteröi tabletin laiterekisteriin.
     *
     * Laite rekisteröidään aina, oliko käyttäjällä yritys tai ei.
     */
    fun login(email: String, password: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, sessionMessage = null)
            supabase.signIn(email, password)
                .onSuccess { auth ->
                    deviceStore.saveAuth(email, auth)
                    _state.value = _state.value.copy(
                        loading = false,
                        loggedIn = true,
                        userEmail = email,
                    )
                    val profile = supabase.fetchProfile(auth.accessToken).getOrNull()
                    // Yritys on valinnainen: laite rekisteröidään myös
                    // käyttäjäkohtaisesti. Kirjautuminen rekisteröi laitteen
                    // aina - muuten laiteavainta ei syntyisi lainkaan.
                    ensureDeviceRegistered(
                        accessToken = auth.accessToken,
                        companyId = profile?.companyId,
                        force = true,
                    )
                    // Kirjautumisen jälkeen laite alkaa lähettää live-arvoja
                    // ja pitää yhteyttä yllä sydäntyksellä.
                    startHeartbeatLoop()
                    autoStartLiveTracking()
                    // Päivityksen tarkistus kirjautumisen jälkeen.
                    scheduleUpdateCheck()
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        loading = false,
                        sessionMessage = error.message ?: "Kirjautuminen epäonnistui",
                    )
                }
        }
    }

    /**
     * Vaihdaa käyttäjän.
     *
     * Poistaa vain kirjautumistiedot: laitteen avain, anturien roolit ja
     * Testo-lähde säilyvät, joten uusi käyttäjä pääsee heti mittaamaan.
     */
    fun logout() {
        viewModelScope.launch {
            deviceStore.clearAuth()
            // Sydänmentys ja live-lähetys loppuvat, jotta laite ei jää
            // lähettämään edellisen käyttäjän lukuja.
            heartbeatJob?.cancel()
            heartbeatJob = null
            stopMeasurement()
            _state.value = _state.value.copy(
                loggedIn = false,
                userEmail = null,
                customers = emptyList(),
                deviceScope = "",
                sessionMessage = null,
                syncError = null,
                cloudConnected = false,
                lastHeartbeatAt = null,
                heartbeatError = null,
            )
        }
    }

    // ------------------------------------------------------------- päivitys

    /**
     * Tarkistaa, onko palvelimella uudempi versio.
     *
     * Käyttäjä painaa nappia Asetukset > Käyttäjä -välilehdellä. Tulos
     * näytetään viestinä ja uusempi versio ilmestyy myös yläreunan
     * "PÄÄVITYS"-pilleriksi.
     */
    fun checkForUpdate() {
        viewModelScope.launch {
            applyUpdateResult(updateSource.fetch(), showError = true)
        }
    }

    /**
     * Aikatauluttaa automaattisen päivityksen tarkistuksen.
     *
     * Tarkistus tehdään hetken kuluttua käynnistyksestä. Se ei vaadi
     * kirjautumista, koska julkaistu versio on kaikkien saatavilla, eikä se
     * estä mitään muuta toimintaa eikä näytä virhettä: verkkohäiriö jää
     * huomaamatta.
     */
    private fun scheduleUpdateCheck() {
        updateCheckJob?.cancel()
        updateCheckJob = viewModelScope.launch {
            delay(UPDATE_CHECK_DELAY_MS)
            applyUpdateResult(updateSource.fetch(), showError = false)
        }
    }

    /**
     * Kirjaa päivityksen tarkistuksen tuloksen tilaan.
     *
     * @param info palvelimella julkaistu versio (null, jos haku epäonnistui)
     * @param showError näytetäänkö virhetilanne käyttäjälle
     */
    private fun applyUpdateResult(info: AppUpdateInfo?, showError: Boolean) {
        if (info == null) {
            // Automaattinen tarkistus ei näytä virhettä: käyttäjä ei ole
            // pyytänyt tarkistusta eikä verkkohäiriö kuulu mittauksen piiriin.
            if (showError) {
                _state.value = _state.value.copy(
                    updateCheckMessage = "Päivityksen tarkistus epäonnistui.",
                )
            }
            return
        }

        if (AppVersion.isNewer(info.versionName, BuildConfig.VERSION_NAME)) {
            _state.value = _state.value.copy(
                updateAvailable = info,
                updateCheckMessage = "Uusi versio ${info.versionName} on saatavilla.",
            )
        } else {
            _state.value = _state.value.copy(
                updateAvailable = null,
                updateCheckMessage = "Sovellus on ajan tasalla (${BuildConfig.VERSION_NAME}).",
            )
        }
    }

    /**
     * Varmistaa, että tabletti on rekisteröity bc-smartappin
     * `r1_devices`-rekisteriin.
     *
     * Laite voi olla yrityskohtainen tai käyttäjäkohtainen: yritystä ei
     * tarvita, jotta laite toimii. Onnistuminen tallentaa aina laitteen
     * avaimen ja tunnuksen.
     *
     * @param accessToken käyttäjän access token
     * @param companyId käyttäjän yritys (valinnainen)
     * @param force rekisteröidään vaikka laite olisi jo rekisteröity
     */
    private suspend fun ensureDeviceRegistered(
        accessToken: String,
        companyId: String? = null,
        force: Boolean = false,
    ) {
        val user = _state.value.userEmail
        val result = sessionManager.ensureDeviceRegistered(
            accessToken = accessToken,
            companyId = companyId,
            user = user,
            force = force,
        )
        when {
            result.isSuccess -> {
                _state.value = _state.value.copy(
                    deviceError = null,
                    deviceRegistered = true,
                    cloudConnected = true,
                    deviceScope = if (companyId != null) "Yrityskohtainen laite" else "Käyttäjäkohtainen laite",
                )
            }
            // Laite on jo rekisteröity tälle käyttäjälle: avainta ei
            // kierretä uudelleen.
            result.exceptionOrNull() is AlreadyRegisteredException -> {
                _state.value = _state.value.copy(
                    deviceRegistered = true,
                    deviceError = null,
                )
            }
            else -> {
                _state.value = _state.value.copy(
                    deviceRegistered = false,
                    deviceError = result.exceptionOrNull()?.message
                        ?: "Laitteen rekisteröinti epäonnistui",
                )
            }
        }
        syncCustomers(accessToken)
        syncProjects(accessToken)
    }

    /**
     * Synkronoi mittausprojektit, joihin mittauksen voi tallentaa.
     *
     * Projektit luodaan ja määritellään web-käyttöliittymässä. Tabletti
     * valitsee vain sen, mihin projektiin mittauksen näytteet tallennetaan.
     */
    private suspend fun syncProjects(accessToken: String) {
        projectSync.withLock { syncProjectsLocked(accessToken) }
    }

    private suspend fun syncProjectsLocked(accessToken: String) {
        supabase.listProjects(accessToken)
            .onSuccess { projects ->
                // Käsinsyötetyt arvot haetaan erikseen: sarake voi puuttua
                // vanhasta tietokannasta, jolloin mittaus toimii ilman niitä.
                val points = supabase.listProjectManualPoints(accessToken).getOrDefault(emptyMap())
                // Kompressorikatalogi haetaan samalla tavalla: ilman sitä
                // mittaus toimii, mutta massavirtaa ei arvioida.
                val catalogue = supabase.loadCompressorCatalogue(accessToken).getOrDefault(emptyMap())
                val withPoints = projects.map { project ->
                    project.copy(manualPoints = points[project.id] ?: emptyMap())
                }
                val stored = deviceStore.activeProjectId.firstOrNull()
                val current = _state.value.projectId
                // Näytöllä oleva valinta voittaa, jotta taustahaku ei vaihda
                // projektia kesken valinnan. Muuten palautetaan viimeksi tallennettu.
                val selected = withPoints.firstOrNull { it.id == current }
                    ?: withPoints.firstOrNull { it.id == stored }
                _state.value = _state.value.copy(
                    projects = withPoints,
                    compressors = catalogue,
                    projectId = selected?.id,
                    projectError = null,
                )
                applyProjectMeasurementSettings()
            }
            .onFailure { error ->
                _state.value = _state.value.copy(
                    projectError = error.message ?: "Projektien haku epäonnistui",
                )
            }
    }

    /**
     * Hakee projektit uudelleen, kun käyttäjä avaa valitsimen.
     *
     * Lista voi olla tyhjä, jos tabletti käynnistyi ennen kuin 4G-yhteys
     * ehti nousta. Valitsin näyttää haun ajan pienen lataustilan.
     */
    fun refreshProjectsForPicker() {
        viewModelScope.launch {
            _state.value = _state.value.copy(projectsLoading = true)
            try {
                refreshProjectsNow()
            } finally {
                _state.value = _state.value.copy(projectsLoading = false)
            }
        }
    }

    /**
     * Käynnistää tai pysäyttää etualan projektihaun.
     *
     * Haku tehdään noin kahden minuutin välein vain, kun sovellus on
     * etualalla. Taustalla listaa ei haeta.
     */
    fun setAppForeground(foreground: Boolean) {
        foregroundProjectJob?.cancel()
        foregroundProjectJob = null
        if (!foreground) return
        foregroundProjectJob = viewModelScope.launch {
            while (isActive) {
                delay(PROJECT_REFRESH_INTERVAL_MS)
                refreshProjectsNow()
            }
        }
    }

    /** Hakee projektit, jos käyttäjä on kirjautunut. */
    private suspend fun refreshProjectsNow() {
        if (!_state.value.loggedIn) return
        val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
        if (token.isNullOrBlank()) return
        syncProjects(token)
    }

    /**
     * Valitsee mittausprojektin, johon näytteet tallennetaan.
     *
     * Valinta tallennetaan laitteelle, jotta sama projekti on valmiina
     * seuraavassakin mittauksessa.
     *
     * @param projectId projektin tunnus, tai null jos valinta poistetaan
     */
    fun selectProject(projectId: String?) {
        viewModelScope.launch {
            deviceStore.setActiveProject(projectId)
            _state.value = _state.value.copy(projectId = projectId)
            applyProjectMeasurementSettings()
        }
    }

    /**
     * Asettaa mittauksen toiminnon: jäähdytys tai lämmitys.
     *
     * Ilma-ilmalämpöpumpussa (ILP) lämmityksessä lämpöteho mitataan
     * lauhduttimen puolelta.
     *
     * @param heatingMode true, kun mitataan lämmitystoimintoa
     */
    fun setHeatingMode(heatingMode: Boolean) {
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId }
        val effective = heatingMode && project?.supportsHeatingMode() == true
        _state.value = _state.value.copy(heatingMode = effective)
        engine.setHeatingMode(effective)
    }

    /**
     * Mittausprojekti, johon näytteet tallennetaan.
     */
    private fun currentProject(): R1Project? =
        _state.value.projects.firstOrNull { it.id == _state.value.projectId }

    /**
     * Ottaa projektin mittausasetukset käyttöön.
     *
     * Korkeapainetta mitataan vain, jos siinä on päätetty: ilmalämpöpumpuissa
     * se jää usein mittaamatta, ja silloin lämpöteho lasketaan puolen
     * lämpötiloista ja virtauksesta.
     *
     * Projektin käsinsyötetyt arvot täydentävät antureita: arvoa käytetään
     * vain, kun mittarilta ei tule lukemaa. Käyttäjän sovellukseen syöttämä
     * arvo voittaa projektin arvon.
     */
    private fun applyProjectMeasurementSettings() {
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId }
        val equipment = project?.equipmentType
        engine.setAutomaticIlpMode(project?.supportsHeatingMode() == true)
        // ILP:n toimintila: käsin valittu tila voittaa automaattisen
        // tunnistuksen. "auto" ja tyhjä arvo jättävät tunnistuksen käyttöön.
        val manualMode = if (project?.supportsHeatingMode() == true) {
            IlpOperatingMode.manualMode(project.operatingMode)
        } else {
            null
        }
        engine.setManualIlpMode(manualMode)
        val measured = project?.measuresHighPressure() ?: true
        engine.setHighPressureMeasured(measured)
        // Syöttövaihe tulee verkkokäyttöliittymästä: kaikki sovellukset
        // käyttävät samaa vaihetta, joten sitä ei valita tabletilla.
        val phase = SupplyPhase.fromProjectCode(project?.supplyPhase)
        if (phase != _state.value.supplyPhase) {
            engine.setSupplyPhase(phase)
            _state.value = _state.value.copy(supplyPhase = phase)
        }
        // Mittauskanava tulee samoin projektista: 1-vaihetilanteessa luetaan
        // valitun vaiheen lukema (oletus C/L3), 3-vaihetilanteessa kanava ei
        // vaikuta.
        engine.setElectricalChannel(project?.electricalMeterChannel)
        // Kompressori tulee projektista: valinta on tehty verkkokäyttöliittymässä.
        val compressor = project?.compressorModelId?.let { _state.value.compressors[it] }
        engine.setCompressor(compressor)
        val values = projectManualValues(project?.manualPoints ?: emptyMap())
        engine.setProjectValues(values)
        applyProjectElectricalMeter(project)
        syncEngineState()
    }

    /**
     * Ottaa projektin sähkömittarin käyttöön.
     *
     * Mittari tallennetaan mittausprojektiin, jotta verkkokäyttöliittymä,
     * mittausasema ja tabletti näyttävät saman mittarin. Shelly-mittarin
     * osoite tulee samasta paikasta, joten tabletti lukee oman
     * lähiverkkonsa mittarin.
     *
     * @param project valittu mittausprojekti
     */
    private fun applyProjectElectricalMeter(project: R1Project?) {
        val code = project?.electricalMeter?.takeIf { it.isNotBlank() } ?: return
        val source = ElectricalSource.fromProjectCode(code)
        if (source != _state.value.electricalSource) {
            engine.setElectricalSource(source)
            _state.value = _state.value.copy(electricalSource = source)
        }
        if (source != ElectricalSource.Shelly) {
            stopShellyPolling()
            return
        }
        val host = project.electricalMeterHost?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (host == _state.value.shellyHost) {
            startShellyPolling()
            return
        }
        _state.value = _state.value.copy(shellyHost = host)
        viewModelScope.launch { deviceStore.setShellyHost(host) }
        startShellyPolling()
    }

    /**
     * Aloittaa tallennusjakson.
     *
     * Lukemat tallentuvat projektiin vain jakson aikana. Ennen jaksoa
     * mittaus näkyy vain livenä, joten käyttäjä ehtii kytkeä ja tarkistaa
     * anturit ennen tallennuksen aloittamista.
     */

    /**
     * Tallentaa tiiveys- tai tyhjiöintikokeen lähtöpisteen pilveen.
     *
     * Lähtöpiste on tallennuksen aloituksen ensimmäinen lukema, ei erillistä
     * kuittausta. Tallennuksen jatkuessa täydennetään vain puuttuvat kanavat.
     */
    private fun captureTestBaseline(replace: Boolean) {
        if (!_state.value.recordingActive) return
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId } ?: return
        val kind = PressureTest.kindOf(project) ?: return
        val channels = PressureTest.channelsOf(project)
        val existing = if (replace) null else PressureTest.parseBaseline(project.testBaseline)
        if (!replace && PressureTest.isComplete(existing, kind, channels)) return
        val sensors = engine.state.value.sensors
        val at = existing?.at ?: java.time.Instant.now().toString()
        val temps = listOfNotNull(sensors.tSuctionC, sensors.tDischargeC, sensors.tExpansionOutC, sensors.tLiquidC)
        val mean = if (temps.isEmpty()) null else temps.average()
        val baseline = PressureTest.mergeFirstReadings(
            existing = existing,
            kind = kind,
            channels = channels,
            at = at,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            vacuumMbar = PressureTest.vacuumMbarFromGauge(sensors.vacuumBarG),
            temperature = mean,
        )
        if (baseline == project.testBaseline) return
        val next = project.copy(testBaseline = baseline)
        _state.value = _state.value.copy(
            projects = _state.value.projects.map { if (it.id == project.id) next else it },
        )
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: return@launch
            supabase.patchProjectJson(
                token,
                project.id,
                buildJsonObject { put("test_baseline", baseline) }.toString(),
            ).onFailure { error ->
                _state.value = _state.value.copy(syncError = error.message)
            }
        }
    }

    /** Vaihtaa tiiveyskokeen painekanavat ja tallentaa ne projektiin. */
    fun setTestPressureChannels(low: Boolean, high: Boolean) {
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId } ?: return
        val channels = if (!low && !high) PressureTest.Channels(true, false) else PressureTest.Channels(low, high)
        val json = buildJsonObject {
            put("low", channels.low)
            put("high", channels.high)
        }
        val next = project.copy(testPressureChannels = json)
        _state.value = _state.value.copy(
            projects = _state.value.projects.map { if (it.id == project.id) next else it },
        )
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: return@launch
            supabase.patchProjectJson(
                token,
                project.id,
                buildJsonObject { put("test_pressure_channels", json) }.toString(),
            )
        }
    }

    fun startRecording() {
        val projectId = _state.value.projectId
        if (projectId.isNullOrBlank()) {
            _state.value = _state.value.copy(recordingError = "Valitse mittausprojekti ennen tallennuksen aloittamista.")
            return
        }
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
            if (token.isNullOrBlank()) {
                _state.value = _state.value.copy(recordingError = "Kirjaudu bc-smartappiin, jotta tallennusjakso voidaan aloittaa.")
                return@launch
            }
            val deviceId = deviceStore.deviceId()
            supabase.startRecordingSession(token, projectId, deviceId)
                .onSuccess { id ->
                    _state.value = _state.value.copy(
                        recordingActive = true,
                        recordingSessionId = id,
                        recordingStartedAt = Instant.now(),
                        recordingError = null,
                    )
                    // Lähtöpiste on tallennuksen aloitus, ei erillinen kuittaus.
                    captureTestBaseline(replace = true)
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(recordingError = error.message)
                }
        }
    }

    /** Lopettaa käynnissä olevan tallennusjakson. */
    fun stopRecording() {
        val sessionId = _state.value.recordingSessionId ?: return
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
            if (token.isNullOrBlank()) {
                _state.value = _state.value.copy(recordingError = "Kirjaudu bc-smartappiin, jotta tallennusjakso voidaan lopettaa.")
                return@launch
            }
            supabase.stopRecordingSession(token, sessionId)
                .onSuccess {
                    _state.value = _state.value.copy(
                        recordingActive = false,
                        recordingSessionId = null,
                        recordingStartedAt = null,
                        recordingError = null,
                    )
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(recordingError = error.message)
                }
        }
    }

    /**
     * Synkronoi asiakkaat, joille käyttäjä voi kirjoittaa raportteja.
     *
     * Synkronointi noudattaa käyttäjän oikeuksia, joten tabletti näyttää
     * vain ne asiakkaat, joille raportti saa kirjoittaa.
     */
    private suspend fun syncCustomers(accessToken: String) {
        supabase.fetchReportableCustomers(accessToken)
            .onSuccess { customers ->
                _state.value = _state.value.copy(customers = customers)
            }
    }

    // ------------------------------------------------------------- anturit

    /**
     * Palauttaa tallennetun Testo Smart -osoitteen.
     *
     * Käsin annettu osoite on etusijalla. Muuten käytetään viimeisimmän
     * löydetyn osoitetta, jotta yhteys toimii myös silloin, kun mittaus on
     * jo käynnissä (silloin Testo Smart ei lähetä discovery-broadcastia).
     */
    private suspend fun restoreTestoSource() {
        val manual = deviceStore.testoHost()
        val restored = deviceStore.lastTestoHost()

        testo.setManualHost(manual)
        testo.setRestoredHost(restored)

        _state.value = _state.value.copy(
            testoManualHost = manual,
            testoSource = testo.hostSource.label,
            testoHost = testo.resolvedHost,
        )
    }

    /**
     * Asettaa Testo Smart -palvelimen osoitteen käsin.
     *
     * Tyhjä arvo palauttaa automaattisen haun (discovery-broadcast).
     */
    fun setTestoHost(host: String?) {
        val cleaned = host?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            deviceStore.setTestoHost(cleaned)
            testo.setManualHost(cleaned)
            _state.value = _state.value.copy(
                testoManualHost = cleaned,
                testoSource = testo.hostSource.label,
            )
        }
    }

    /** Palauttaa Testo Smart -osoitteen automaattiseen hakuun. */
    fun clearTestoHost() = setTestoHost(null)

    /**
     * Skannaa lähiverkon Testo Smart -sovellukset käsin.
     *
     * Skannaus käy koko /24-verkon läpi ja palauttaa **kaikki** löydetyt
     * sovellukset. Jos lähiverkossa on kaksi Testo Smart -sovellusta, käyttäjä
     * valitsee oikean listasta.
     */
    fun scanTesto() {
        if (_state.value.testoScanning) return
        _state.value = _state.value.copy(testoScanning = true)
        viewModelScope.launch {
            try {
                testo.scan()
            } finally {
                _state.value = _state.value.copy(testoScanning = false)
            }
        }
    }

    /**
     * Valitsee lähiverkosta löydetyn Testo Smart -sovelluksen.
     *
     * Valinta tallennetaan, joten yhteys toimii myös silloin, kun
     * discovery-broadcastia ei tule.
     *
     * @param candidate käyttäjän valitsema sovellus
     */
    fun selectTestoCandidate(candidate: TestoCandidate) {
        setTestoHost(candidate.host)
    }

    /**
     * Vaihtaa teeman.
     *
     * Valinta tallennetaan laitteelle, joten se säilyy käynnistysten yli.
     *
     * @param mode uusi teema
     */
    fun setThemeMode(mode: ThemeMode) {
        if (_state.value.themeMode == mode) return
        _state.value = _state.value.copy(themeMode = mode)
        viewModelScope.launch { deviceStore.setThemeMode(mode.name) }
    }

    /** Palauttaa tallennetun teeman valinnan. */
    private suspend fun restoreThemeMode() {
        val stored = deviceStore.themeMode.firstOrNull().orEmpty()
        _state.value = _state.value.copy(themeMode = ThemeMode.fromName(stored))
    }

    /** Palauttaa tallennetut Shelly-asetukset. */
    private suspend fun restoreShelly() {
        val host = deviceStore.shellyHost.firstOrNull().orEmpty()
        val stored = deviceStore.shellySubnet.firstOrNull().orEmpty().ifEmpty { "192.168.50" }
        val subnet = currentLanSubnet() ?: stored
        _state.value = _state.value.copy(shellyHost = host, shellySubnet = subnet)
        if (subnet != stored) deviceStore.setShellySubnet(subnet)
        if (host.isNotBlank()) startShellyPolling()
    }

    /** Palauttaa painelähteen valinnan. */
    private suspend fun restorePressureSource() {
        val stored = deviceStore.pressureSource.firstOrNull()
        val source = PressureSource.fromName(stored)
        if (source != _state.value.pressureSource) {
            _state.value = _state.value.copy(pressureSource = source)
        }
    }

    /** Palauttaa tallennetut kanavakohtaiset roolit. */
    private suspend fun restoreChannelRoles() {
        val stored = deviceStore.channelRoles()
        val roles = stored.mapNotNull { (key, name) ->
            val role = ProbeRole.fromName(name)
            if (role == ProbeRole.None) null else key to role
        }.toMap()
        if (roles.isNotEmpty()) {
            _state.value = _state.value.copy(channelRoles = roles)
        }
    }

    /** Palauttaa tallennetut kanavakohtaiset mittauspaikat. */
    private suspend fun restoreChannelSlots() {
        val stored = deviceStore.channelSlots()
        if (stored.isNotEmpty()) {
            _state.value = _state.value.copy(channelSlots = stored)
        }
    }

    /**
     * Asettaa anturikanavan roolin.
     *
     * Rooli rajautuu kanavan tyyppiin: paineanturille tarjotaan vain
     * painerooleja ja lämpötilaanturille vain lämpötilarooleja.
     *
     * @param key kanavan avain (`sarja#kanava`)
     * @param role uusi rooli
     */
    fun setChannelRole(key: String, role: ProbeRole) {
        val roles = _state.value.channelRoles.toMutableMap()
        // Rooli on yksinomainen: toinen kanava samalla roolilla menettää sen.
        roles.entries.removeAll { it.value == role && it.key != key }
        roles[key] = role
        _state.value = _state.value.copy(channelRoles = roles)
        viewModelScope.launch { deviceStore.saveChannelRole(key, role.name) }
        applyLiveData()
    }

    /**
     * Asettaa anturikanavan mittauspaikan.
     *
     * Monipisteisessä kokoonpanossa verkkokäyttöliittymä määrää mitä
     * mitataan, ja käyttäjä valitsee kanavalle paikan. Paikka määrää
     * mittausavaimen, jolla arvo lähetetään, joten sama tehtävä voi
     * toistua usealla kompressorilla ja höyrystimellä.
     *
     * @param key kanavan avain (`sarja#kanava`)
     * @param slotId paikan tunnus (esim. `suction_line_2`) tai null, jolloin
     *   sidonta poistetaan
     */
    fun setChannelSlot(key: String, slotId: String?) {
        val slots = _state.value.channelSlots.toMutableMap()
        if (slotId.isNullOrBlank()) {
            slots.remove(key)
        } else {
            // Paikka on yksinomainen: toinen kanava samalla paikalla menettää sen.
            slots.entries.removeAll { it.value == slotId && it.key != key }
            slots[key] = slotId
        }
        _state.value = _state.value.copy(channelSlots = slots)
        viewModelScope.launch { deviceStore.saveChannelSlot(key, slotId) }
        applyLiveData()
    }

    /**
     * Asettaa ilmanvirtauksen mittauskohtaan tiedot.
     *
     * @param key kanavan avain (`sarja#kanava`)
     * @param duct mittauskohta
     */
    fun setAirDuct(key: String, duct: AirDuct) {
        val ducts = _state.value.airDucts.toMutableMap()
        ducts[key] = duct
        _state.value = _state.value.copy(airDucts = ducts)
        applyLiveData()
    }

    /**
     * Asettaa kylmäaineen.
     *
     * Kylmäaine valitaan R1-sovelluksessa. Valinta tulee tallentaa
     * erikseen ([saveRefrigerant]), jotta käyttäjä näkee, mitä projektille
     * on kirjoitettu.
     *
     * @param value kylmäaineen tunnus, esimerkiksi `R410A`
     */
    fun setRefrigerant(value: String) {
        engine.setRefrigerant(value)
        _state.value = _state.value.copy(refrigerant = value)
    }

    /**
     * Tallentaa kylmäaineen mittausprojektiin.
     *
     * Projekti on kylmäaineen omistaja: kun valinta tallennetaan, muut
     * sovellukset ja verkkokäyttöliittymä näyttävät saman kylmäaineen.
     */
    fun saveRefrigerant() {
        val value = _state.value.refrigerant
        saveProjectField("refrigerant", value, "Kylmäaine tallennettu projektiin.")
    }

    /**
     * Tallentaa yhden projektikentän.
     *
     * @param key kentän nimi
     * @param value arvo
     * @param successMessage onnistumisviesti
     */
    private fun saveProjectField(key: String, value: String, successMessage: String) {
        val projectId = _state.value.projectId
        if (projectId.isNullOrBlank()) {
            _state.value = _state.value.copy(
                projectMessage = "Valitse mittausprojekti ennen tallennusta.",
            )
            return
        }
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
            if (token.isNullOrBlank()) {
                _state.value = _state.value.copy(
                    projectMessage = "Kirjaudu sisään, jotta asetuksen voi tallentaa.",
                )
                return@launch
            }
            supabase.updateProject(token, projectId, mapOf(key to value))
                .onSuccess {
                    _state.value = _state.value.copy(projectMessage = successMessage)
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        projectMessage = "Tallennus epäonnistui: ${error.message ?: "tuntematon virhe"}",
                    )
                }
        }
    }

    /** Asettaa laitteen tyypin. */
    fun setDeviceType(value: DeviceType) {
        engine.setDeviceType(value)
        _state.value = _state.value.copy(deviceType = value)
    }

    /**
     * Asettaa sähkötehon lähteen. */
    fun setElectricalSource(value: ElectricalSource) {
        engine.setElectricalSource(value)
        _state.value = _state.value.copy(electricalSource = value)
        if (value == ElectricalSource.Shelly) {
            startShellyPolling()
        } else {
            stopShellyPolling()
            _state.value = _state.value.copy(shellyConnected = false)
        }
    }

    /**
     * Asettaa Shelly-mittarin osoitteen.
     *
     * Osoite tallennetaan laitteelle ja mittarin lukeminen alkaa heti, jotta
     * käyttäjä näkisi lukemat ennen tallennusta. Osoite tarkistetaan
     * tallennuksessa, joten keskeneräinen kirjoitus ei aiheuta virhettä.
     *
     * @param host mittarin IP-osoite
     */
    fun setShellyHost(host: String) {
        val cleaned = host.trim()
        _state.value = _state.value.copy(shellyHost = cleaned, electricalMessage = null)
        val validated = runCatching { shelly.validateHost(cleaned) }.getOrNull()
        if (validated == null) {
            stopShellyPolling()
            _state.value = _state.value.copy(shellyConnected = false)
            return
        }
        viewModelScope.launch { deviceStore.setShellyHost(validated) }
        startShellyPolling()
    }

    /**
     * Asettaa lähiverkon, josta Shelly-mittareita etsitään.
     *
     * @param subnet verkon alkuosa, esimerkiksi `192.168.50`
     */
    fun setShellySubnet(subnet: String) {
        val cleaned = subnet.trim().trimEnd('.').ifEmpty { "192.168.50" }
        _state.value = _state.value.copy(shellySubnet = cleaned)
        viewModelScope.launch { deviceStore.setShellySubnet(cleaned) }
    }

    /**
     * Palauttaa tabletin nykyisen lähiverkon alkuosan (esim. `192.168.1`)
     * WiFi-liitännän IPv4-osoitteesta, tai null jos verkkoa ei löydy.
     */
    private fun currentLanSubnet(): String? = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }
            .mapNotNull { (it as? java.net.Inet4Address)?.takeIf { a -> a.isSiteLocalAddress } }
            .firstOrNull()?.hostAddress?.substringBeforeLast('.')
    }.getOrNull()

    /**
     * Etsii Shelly-mittareita lähiverkosta.
     *
     * Haku kysyy jokaiselta osoitteelta ensin Gen2-rajapintaa ja tarvittaessa
     * Gen1-rajapintaa. Vain laite, joka vastaa kolmella vaiheella, hyväksytään.
     */
    fun scanShelly() {
        // Lähiverkko luetaan aina tabletin nykyisestä WiFistä, jotta haku ei jää
        // edellisen kohteen (esim. kotiverkon) verkkoon.
        val detected = currentLanSubnet()
        if (detected != null && detected != _state.value.shellySubnet) {
            _state.value = _state.value.copy(shellySubnet = detected)
            viewModelScope.launch { deviceStore.setShellySubnet(detected) }
        }
        val subnet = _state.value.shellySubnet
        _state.value = _state.value.copy(
            shellyHosts = emptyList(),
            shellyScanStatus = "Haetaan Shelly-mittareita verkosta $subnet.0/24…",
        )
        viewModelScope.launch {
            val found = runCatching { shelly.scan(subnet) }.getOrElse { error ->
                _state.value = _state.value.copy(
                    shellyScanStatus = "Haku epäonnistui: ${error.message ?: "tuntematon virhe"}",
                )
                return@launch
            }
            _state.value = _state.value.copy(
                shellyHosts = found,
                shellyScanStatus = if (found.isEmpty()) {
                    "Verkosta $subnet.0/24 ei löytynyt Shelly-mittareita."
                } else {
                    "Löytyi ${found.size} Shelly-mittaria: ${found.joinToString(", ")}"
                },
            )
        }
    }

    /**
     * Tallentaa valitun sähkömittarin ja Shelly-mittarin osoitteen projektiin.
     *
     * Mittari tallennetaan mittausprojektiin, jotta verkkokäyttöliittymä ja
     * mittausasema näyttävät saman mittarin.
     */
    fun saveElectricalMeter() {
        val state = _state.value
        val projectId = state.projectId
        if (projectId.isNullOrBlank()) {
            _state.value = state.copy(electricalMessage = "Valitse mittausprojekti ennen mittarin tallennusta.")
            return
        }
        val source = state.electricalSource
        val host = if (source == ElectricalSource.Shelly) {
            val validated = runCatching { shelly.validateHost(state.shellyHost) }.getOrElse { error ->
                _state.value = state.copy(electricalMessage = error.message)
                return
            }
            validated
        } else {
            null
        }
        if (source == ElectricalSource.Shelly && host.isNullOrBlank()) {
            _state.value = state.copy(electricalMessage = "Anna Shelly-mittarin IP-osoite ennen tallennusta.")
            return
        }
        viewModelScope.launch {
            val token = deviceStore.accessToken()
            if (token.isNullOrBlank()) {
                _state.value = _state.value.copy(electricalMessage = "Kirjaudu sisään, jotta mittarin voi tallentaa.")
                return@launch
            }
            val code = source.projectCode.ifBlank { null }
            supabase.saveElectricalMeter(token, projectId, code, host)
                .onSuccess {
                    _state.value = _state.value.copy(electricalMessage = "Sähkömittari tallennettu projektiin.")
                    if (host != null) deviceStore.setShellyHost(host)
                    // Päivitä paikallinen projektikopio: muuten applyProjectElectricalMeter
                    // palauttaa vanhan osoitteen kenttään, kunnes projektit haetaan uudelleen.
                    _state.value = _state.value.copy(
                        projects = _state.value.projects.map {
                            if (it.id == projectId) it.copy(electricalMeter = code, electricalMeterHost = host) else it
                        },
                    )
                    applyProjectMeasurementSettings()
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        electricalMessage = "Mittarin tallennus epäonnistui: ${error.message ?: "tuntematon virhe"}",
                    )
                }
        }
    }

    /**
     * Lukee Shelly-mittarin lukemia taustalla.
     *
     * Lukeminen alkaa, kun lähde on Shelly ja osoite on asetettu. Lukemat
     * syötetään samaan mittausmuotoon kuin ESP32-mittasalkun data, joten
     * laskenta ei erota lähteitä.
     */
    private fun startShellyPolling() {
        val host = _state.value.shellyHost.ifBlank { return }
        stopShellyPolling()
        shellyJob = viewModelScope.launch {
            while (isActive) {
                val reading = runCatching { shelly.read(host) }.getOrNull()
                if (reading != null) {
                    _state.value = _state.value.copy(shellyConnected = true)
                    engine.updateElectrical(reading.toElectrical())
                    syncEngineState()
                } else {
                    _state.value = _state.value.copy(shellyConnected = false)
                }
                delay(SHELLY_POLL_INTERVAL_MS)
            }
        }
    }

    /** Lopettaa Shelly-mittarin lukemisen. */
    private fun stopShellyPolling() {
        shellyJob?.cancel()
        shellyJob = null
    }

    /** Asettaa käsin syötetyn sähkötehon (kW). */
    fun setManualPowerKw(value: Double?) {
        engine.setManualPowerKw(value)
        _state.value = _state.value.copy(manualPowerKw = value)
    }

    /**
     * Asettaa käsin syötetyt sähköarvot.
     *
     * Tehon voi antaa suoraan (kW) tai antaa virran, jännitteen ja tehokerroin,
     * jolloin teho arvioidaan: P = U · I · cos φ.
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
        engine.setManualElectrical(powerKw, currentA, voltageV, powerFactor)
        _state.value = _state.value.copy(
            manualPowerKw = powerKw,
            manualCurrentA = currentA,
            manualVoltageV = voltageV,
            manualPowerFactor = powerFactor,
        )
        syncEngineState()
    }

    /**
     * Asettaa käsin syötetyn mittauspisteen arvon.
     *
     * Käsinarvo täydentää anturin: sitä käytetään vain, kun anturi ei
     * lähetä lukemaa. Tyhjä arvo poistaa käsinarvon.
     *
     * @param key mittauspiste
     * @param value arvo tai null
     */
    fun setManualSensor(key: ManualSensorKey, value: Double?) {
        engine.setManualSensor(key, value)
        syncEngineState()
        persistProjectManualPoint(key, value)
    }

    /**
     * Kirjoittaa käsinarvon projektiin samaan manual_points-objektiin
     * kuin web ja PC. Virtaama kirjoitetaan myös sarakkeeseen (0 tyhjentää).
     */
    private fun persistProjectManualPoint(key: ManualSensorKey, value: Double?) {
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId } ?: return
        val next = project.manualPoints.toMutableMap()
        if (value == null) next.remove(key.payloadKey) else next[key.payloadKey] = value
        val updated = project.copy(manualPoints = next)
        _state.value = _state.value.copy(
            projects = _state.value.projects.map { if (it.id == project.id) updated else it },
        )
        engine.setProjectValues(projectManualValues(next))
        syncEngineState()
        viewModelScope.launch {
            val token = deviceStore.accessToken() ?: return@launch
            val body = buildJsonObject {
                putJsonObject("manual_points") {
                    next.forEach { (point, number) -> put(point, number) }
                }
                put("updated_at", java.time.Instant.now().toString())
                when (key.payloadKey) {
                    "evap_flow" -> put("evap_flow_l_min", value?.takeIf { it > 0 } ?: 0.0)
                    "cond_flow" -> put("cond_flow_l_min", value?.takeIf { it > 0 } ?: 0.0)
                }
            }.toString()
            supabase.patchProjectJson(token, project.id, body).onFailure { error ->
                _state.value = _state.value.copy(syncError = error.message)
            }
        }
    }

    /** Asettaa vertailu-COP:n. */
    fun setReferenceCop(value: Double) {
        engine.setReferenceCop(value)
        _state.value = _state.value.copy(referenceCop = value)
    }

    /** Asettaa kompressorin (EN12900-kertoimella tai pyyhkäisytilavuudella). */
    fun setCompressor(compressor: fi.remonttireitti.r1.compressor.Compressor?) {
        engine.setCompressor(compressor)
    }

    /** Asettaa yleistilan pyyhkäisytilavuuden (m3/h). */
    fun setGenericDisplacement(value: Double?) {
        engine.setGenericDisplacement(value)
    }

    // ------------------------------------------------------- kylmäaine / vaaka

    /** Asettaa vaaalta luetun painon (kg). */
    fun setScaleWeight(kg: Double?) {
        engine.setScaleWeight(kg)
        _state.value = _state.value.copy(scale = engine.state.value.scale)
    }

    /** Asettaa vaakan nollapisteen (kg). */
    fun setScaleZero(kg: Double?) {
        engine.setScaleZero(kg)
        _state.value = _state.value.copy(scale = engine.state.value.scale)
    }

    /** Kirjaa kylmäaineen lisäyksen tai talteenoton. */
    fun addCharge(action: ChargeAction, kg: Double, note: String? = null) {
        engine.addCharge(action, kg, note)
        _state.value = _state.value.copy(scale = engine.state.value.scale)
    }

    /** Tyhjentää kylmäaineen merkinnät. */
    fun clearCharges() {
        engine.clearCharges()
        _state.value = _state.value.copy(scale = engine.state.value.scale)
    }

    // ------------------------------------------------------------- mittaus

    /** Käynnistää mittauksen. */
    fun startMeasurement() {
        // Mittaus käynnistyy myös ilman Testo-yhteyttä: käyttöliittymä
        // kertoo, ettei anturidataa ole.
        _state.value = _state.value.copy(measuring = true)
        engine.setRunning(true)
        startSyncLoop()
        startHistoryLoop()
        // Mittaus jää käyntiin myös sähkökatkon yli, joten tila tallennetaan
        // laitteelle: käynnistys tietää palauttaa mittauksen.
        viewModelScope.launch { deviceStore.setMeasurementActive(true) }
        // Etukäteispalvelu pitää prosessin elossa taustalla.
        MeasurementKeepAliveService.sync(context, measuring = true)
        // Ensimmäinen lähetys heti, jotta syy (esim. kirjautuminen
        // puuttuu) näkyy ilman kymmenen sekunnin odotusta.
        viewModelScope.launch { flushPending() }
    }

    /** Pysäyttää mittauksen. */
    fun stopMeasurement() {
        _state.value = _state.value.copy(measuring = false)
        engine.setRunning(false)
        syncJob?.cancel()
        syncJob = null
        sendJob?.cancel()
        sendJob = null
        historyJob?.cancel()
        historyJob = null
        viewModelScope.launch { deviceStore.setMeasurementActive(false) }
        // Etukäteispalvelua ei tarvita, kun mittaus ei käynnissä.
        MeasurementKeepAliveService.sync(context, measuring = false)
        viewModelScope.launch {
            capturePendingSample()
            flushPending()
        }
    }

    /**
     * Palauttaa sähkökatkon jälkeen käynnissä olleen tallennusjakson.
     *
     * Käynnistyksessä palvelimelta kysytään projektin avoin tallennusjakso.
     * Jos sellainen löytyy, tallennus jatkuu samaan jaksoon: uutta jaksoa
     * ei luoda, jottei mittauksen historia katkea.
     *
     * Jos tunnus tai projekti puuttuu, mitään ei tehdä - käyttäjä aloittaa
     * mittauksen käsin eikä sovellus kaadu.
     *
     * @return true, kun tilanne on selvitetty; false, kun pilvi ei ollut
     *   tavoitettavissa ja kysely pitää uusiaa
     */
    private suspend fun restoreRecordingSession(): Boolean {
        // Sähkökatkon jälkeen pilvi ei ehdi aina käynnistyä ennen sovellusta,
        // jolloin projektilistaa ei ole synkattu. Tallennettu projektitunnus
        // pelastaa tilanteen: mittaus jatkuu samaan projektiin.
        val projectId = _state.value.projectId
            ?: deviceStore.activeProjectId.firstOrNull()
        if (projectId.isNullOrBlank()) {
            // Ei projektia: käyttäjä valitsee projektin ja aloittaa käsin.
            return true
        }

        var token = deviceStore.accessToken()
        if (token.isNullOrBlank()) {
            token = sessionManager.refreshAccessToken()
        }
        if (token.isNullOrBlank()) {
            // Istuntoa ei voi uudistaa: yritetään hetken kuluttua uudelleen.
            scheduleRestoreRetry()
            return false
        }

        var result = supabase.findOpenRecordingSession(token, projectId)
        if (result.isFailure) {
            // Access token voi olla vanhentunut. Istunto uudistetaan ja
            // kysely tehdään uudelleen, jotta sähkökatkon jälkeen mittaus
            // käynnistyy ilman kirjautumista.
            val refreshed = sessionManager.refreshAccessToken()
            if (!refreshed.isNullOrBlank() && refreshed != token) {
                result = supabase.findOpenRecordingSession(refreshed, projectId)
            }
        }
        if (result.isFailure) {
            // Pilvi ei ollut tavoitettavissa: yritetään hetken kuluttua
            // uudelleen, jotta mittaus jatkuu myös hitaalla yhteydellä.
            scheduleRestoreRetry()
            return false
        }
        val openSession = result.getOrNull()
        if (openSession != null && RecordingSessionGuard.isForeign(openSession.deviceId, deviceStore.deviceId())) {
            val label = supabase.deviceLabel(deviceStore.accessToken() ?: token, openSession.deviceId)
            _state.value = _state.value.copy(
                recordingActive = false,
                recordingSessionId = null,
                recordingStartedAt = null,
                recordingError = RecordingSessionGuard.message(label),
            )
            return true
        }

        // Projekti näytetään käyttöliittymässä ja näytteet tallennetaan
        // siihen, joten tunnus varmistetaan myös silloin, kun pilvi ei
        // ollut käynnistyksessä tavoitettavissa.
        if (_state.value.projectId.isNullOrBlank()) {
            _state.value = _state.value.copy(projectId = projectId)
        }

        val decision = StartupRecovery.decide(
            StartupSituation(
                hasAccessToken = true,
                hasProject = true,
                measurementWasRunning = deviceStore.isMeasurementActive(),
                openRecordingSessionId = openSession?.id,
                currentRecordingSessionId = _state.value.recordingSessionId,
            ),
        )
        if (!decision.resumeMeasurement) return true

        decision.recordingSessionId?.let { sessionId ->
            if (_state.value.recordingSessionId != sessionId) {
                _state.value = _state.value.copy(
                    recordingActive = true,
                    recordingSessionId = sessionId,
                    // Alkoaika tulee palvelimelta, joten kulunut aika on
                    // oikea myös sähkökatkon jälkeen.
                    recordingStartedAt = openSession?.startedAtMillis
                        ?.let { Instant.ofEpochMilli(it) }
                        ?: Instant.now(),
                    recordingError = null,
                )
            }
        }
        // Mittaus käynnistetään, jotta näytteitä syntyy ja ne tallentuvat
        // palautettuun jaksoon.
        if (!_state.value.measuring) startMeasurement()
        return true
    }

    /**
     * Uusii tallennusjakson haun, jos pilvi ei ollut käynnistyksessä
     * tavoitettavissa.
     *
     * Tabletti käynnistyy sähkökatkon jälkeen usein ennen kuin yhteys
     * 4G-verkkoon ehtii palata, joten kyselyä yritetään uudelleen.
     */
    private fun scheduleRestoreRetry() {
        if (restoreRetryJob?.isActive == true) return
        restoreRetryJob = viewModelScope.launch {
            repeat(RESTORE_RETRY_COUNT) {
                delay(RESTORE_RETRY_DELAY_MS)
                if (restoreRecordingSession()) return@launch
            }
        }
    }

    /**
     * Päivittää etukäteispalvelun tilan.
     *
     * Palvelu näyttää ilmoituksessa yhteyden pilveen ja jonossa olevien
     * näytteiden määrän. Tila päivitetään vain tarvittaessa, jotta
     * ilmoitusta ei päivitetä joka sekunti.
     */
    private fun publishKeepAliveStatus() {
        val state = _state.value
        MeasurementKeepAliveService.updateStatus(
            context,
            KeepAliveStatus(
                measuring = state.measuring,
                cloudConnected = state.cloudConnected,
                pendingReadings = state.pendingUpload,
            ),
        )
    }

    /**
     * Lisää mittauspisteen historiaan kahden sekunnin välein.
     *
     * Historia ei nollaudu mittauksen lopetettua, jotta käyttäjä näkee
     * käyrän myös jälkikäteen.
     */
    private fun startHistoryLoop() {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            while (true) {
                engine.recordHistoryPoint()
                publishHistory()
                delay(HISTORY_INTERVAL_MS)
            }
        }
    }

    /** Kopioi historian käyttöliittymän tilaan. */
    private fun publishHistory() {
        val points = engine.history.points()
        val assessments = if (serverAssessments.isNotEmpty()) {
            serverAssessments
        } else {
            // Palvelinta ei ole tavoitettu: näytetään oma pikakartoitus ja
            // sanotaan se ääneen, ettei tulosta luettaisi täydellisenä analysinä.
            listOf(
                Assessment(
                    level = AssessmentLevel.Limitation,
                    title = "Analyysi ei ole palvelimelta",
                    explanation = (assessmentError ?: "Palvelinta ei ole tavoitettu") +
                        ". Alla on tabletin oma pikakartoitus, ei täydellinen analyysi.",
                ),
            ) + AssessmentEngine.evaluate(assessmentInput(), properties)
        }
        val source = if (serverAssessments.isNotEmpty()) {
            "Analyysi laskettu palvelimella · sama moottori kuin bc-smartappissa"
        } else {
            "Analyysi ei ole saatavilla palvelimelta · näytetään tabletin pikakartoitus"
        }
        if (_state.value.history != points ||
            _state.value.assessments != assessments ||
            _state.value.assessmentSource != source
        ) {
            _state.value = _state.value.copy(
                history = points,
                assessments = assessments,
                assessmentSource = source,
            )
        }
    }

    /**
     * Hakee analyysin palvelimelta kymmenen sekunnin välein.
     *
     * Analyysi lasketaan palvelimella, jotta tabletti, mittausasema ja
     * verkkokäyttöliittymä näyttävät saman havainnon.
     */
    private fun startAssessmentLoop() {
        assessmentJob?.cancel()
        assessmentJob = viewModelScope.launch {
            while (true) {
                refreshServerAssessment()
                delay(ASSESSMENT_INTERVAL_MS)
            }
        }
    }

    /**
     * Hakee projektin analyysin palvelimelta.
     *
     * Haku onnistuu vain, kun laite on rekisteröity, käyttäjä on kirjautunut
     * ja mittausprojekti on valittu. Muuten jätetään nykyinen näkymä ennalleen.
     */
    private suspend fun refreshServerAssessment() {
        val projectId = _state.value.projectId
        if (projectId.isNullOrBlank()) return
        val deviceKey = deviceStore.deviceKey()
        if (deviceKey.isNullOrBlank()) return
        val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
        if (token.isNullOrBlank()) return

        supabase.fetchAssessment(token, deviceKey, projectId)
            .onSuccess { response ->
                val items = response.assessment.mapNotNull { item ->
                    if (item.title.isBlank() && item.explanation.isBlank()) return@mapNotNull null
                    Assessment(
                        level = when (item.level) {
                            "warning" -> AssessmentLevel.Warning
                            "limitation" -> AssessmentLevel.Limitation
                            else -> AssessmentLevel.Note
                        },
                        title = item.title,
                        explanation = item.explanation,
                        kind = item.kind,
                        reference = item.reference,
                        action = item.action,
                    )
                }
                serverAssessments = items
                assessmentError = null
                publishHistory()
            }
            .onFailure { error ->
                assessmentError = error.message ?: "Analyysin haku epäonnistui"
            }
    }

    /**
     * Kerää arvioita varten tarvittavat arvot.
     *
     * Väliaineet ja lähtölämpötilat otetaan projektista ja antureista, jotta
     * lähestymislämpötilan havainto nimeää saman lämmönvaihtimen ja väliaineen
     * kuin verkkokäyttöliittymä.
     */
    private fun assessmentInput(): AssessmentInput {
        val engineState = engine.state.value
        val cop = engineState.cop
        val project = _state.value.projects.firstOrNull { it.id == _state.value.projectId }
        val evapSide = R1SideType.fromValue(project?.evapSideType)
        val condSide = R1SideType.fromValue(project?.condSideType)
        return AssessmentInput(
            fluid = engineState.refrigerant.ifBlank { "R410A" },
            expansion = "txv",
            electricalEnabled = true,
            manualRoleCount = 0,
            compressorKnown = engineState.compressor != null,
            lowPressureBarG = engineState.sensors.pLowBarG,
            highPressureBarG = engineState.sensors.pHighBarG,
            suctionTempC = engineState.sensors.tSuctionC,
            dischargeTempC = engineState.sensors.tDischargeC,
            liquidTempC = engineState.sensors.tLiquidC,
            evapSaturationC = cop?.evaporationTempC,
            condSaturationC = cop?.condensingTempC,
            evapMedium = evapSide.label,
            condMedium = condSide.label,
            evapSideType = evapSide.value,
            equipmentType = project?.equipmentType ?: "",
            evapOutC = engineState.sensors.evapOutC ?: engineState.sensors.evapAirOutC,
            condOutC = engineState.sensors.condOutC ?: engineState.sensors.condAirOutC,
            superheatK = cop?.superheatK,
            subcoolingK = cop?.subcoolingK,
            cop = cop?.cop ?: engineState.sideCop ?: engineState.condSideCop,
            electricalPowerW = (cop?.electricalPowerKw ?: engine.effectivePowerKw(engineState))
                ?.times(1000.0),
            analysis = currentAnalysis(),
        )
    }

    /**
     * Mittauksen luotettavuuden analyysit.
     *
     * Laskenta tehdään yhdessä paikassa ([PerformanceAnalysis]) ja tulos
     * jaetaan sekä tulosnäkymälle että arvioille.
     */
    private fun currentAnalysis(): PerformanceAnalysis.Result {
        val engineState = engine.state.value
        return PerformanceAnalysis.evaluate(
            sensors = engine.effectiveSensors(engineState),
            cop = engineState.cop,
            evapCapacityKw = engineState.evapCapacityKw,
            condCapacityKw = engineState.condCapacityKw,
            heatingMode = engineState.heatingMode,
            refrigerant = engineState.refrigerant.ifBlank { "R410A" },
            properties = properties,
        )
    }

    /**
     * Päivittää Testo Smart -yhteyden tilan kuvausta kerran sekunnissa.
     *
     * Näin käyttäjä näkee, milloin viimeisin data saapui, vaikka yhteys olisi
     * jo katkennut.
     */
    private fun startStatusLoop() {
        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            while (true) {
                refreshTestoStatus()
                delay(STATUS_INTERVAL_MS)
            }
        }
    }

    /** Päivittää yhteyden tilan tekstin. */
    private fun refreshTestoStatus() {
        sensorLinks.expireStale()
        val status = testoConnection.status()
        val quality = sensorLinks.snapshot()
        val current = _state.value
        val clock = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))
        val shareText = if (current.lastShareAt > 0L && System.currentTimeMillis() - current.lastShareAt < SHARE_WINDOW_MS) {
            "Jakaa tietoja nyt · ${current.hardwareId}"
        } else {
            "Ei jaa tietoja"
        }
        if (lastEspPressure != null && freshEspPressure() == null && current.espPressureConnected) {
            publishPressures()
        }
        val latest = _state.value
        if (latest.testoStatusText == status.text &&
            latest.testoConnected == status.connected &&
            latest.channelQuality == quality &&
            latest.clockText == clock &&
            latest.shareStatusText == shareText
        ) {
            return
        }
        _state.value = latest.copy(
            testoStatusText = status.text,
            testoConnected = status.connected,
            channelQuality = quality,
            clockText = clock,
            shareStatusText = shareText,
        )
    }

    // ------------------------------------------------------------- synkki

    /**
     * Synkronoi mittaukset bc-smartappiin.
     *
     * Näytteenotto ja lähetys ovat eri silmukoissa, jotta pilven
     * aikakatkaisu ei harvenna näytteitä. Näytteet lähetetään
     * ryhmittäin, jotta 24 h mittaus ei tuota tuhansia yksittäisiä
     * pyyntöjä.
     */
    private fun startSyncLoop() {
        syncJob?.cancel()
        sendJob?.cancel()
        syncJob = viewModelScope.launch {
            while (isActive) {
                capturePendingSample()
                // Mittaus elää: palvelun vartija käynnistää päänäkymän
                // uudelleen, jos tämä merkki jää puuttumaan.
                MeasurementKeepAliveService.reportHeartbeat(context)
                delay(SYNC_INTERVAL_MS)
            }
        }
        sendJob = viewModelScope.launch {
            while (isActive) {
                flushPending()
                delay(SYNC_INTERVAL_MS)
            }
        }
    }

    /** Tallentaa näytteen jonoon, vaikka lähetys olisi kesken. */
    private fun capturePendingSample() {
        val recording = _state.value.recordingActive
        // Näyte tallennetaan levylle vain tallennusjakson aikana: muuten
        // lukema lähetetään vain livenä eikä historiaan pääty mitään.
        val reading = buildReading()
        if (recording && reading != null && offlineQueue.count() < OfflineReadingQueue.MAX_PENDING) {
            offlineQueue.append(reading)
            _state.value = _state.value.copy(pendingUpload = offlineQueue.count())
        }
        if (recording) captureTestBaseline(replace = false)
    }

    /** Lähettää jonossa olevat näytteet. */
    private suspend fun flushPending() {
        sendLock.withLock {
            flushPendingLocked()
        }
    }

    private suspend fun flushPendingLocked() {
        val recording = _state.value.recordingActive
        val reading = if (!recording) buildReading() else null

        // Kirjautumattoman laitteen dataa ei lähetetä, ja syy näytetään.
        if (!_state.value.loggedIn) {
            _state.value = _state.value.copy(
                syncError = "Kirjaudu bc-smartappiin, jotta mittaukset lähtevät.",
                pendingUpload = offlineQueue.count(),
            )
            return
        }

        // Ilman laitteen avainta näytteitä ei voi lähettää. Tämä näytetään
        // käyttäjälle, jotta syy ei jää arvailuun.
        val deviceKey = deviceStore.deviceKey()
        if (deviceKey.isNullOrBlank()) {
            _state.value = _state.value.copy(
                syncError = "Laite ei ole rekisteröity bc-smartappiin - kirjaudu uudelleen (Yhteydet-välilehti)",
                pendingUpload = offlineQueue.count(),
            )
            return
        }

        var token = deviceStore.accessToken()
        if (token.isNullOrBlank()) {
            // Access token puuttuu, mutta refresh tokenilla istunto voidaan
            // vielä uudistaa - käyttäjän ei tarvitse kirjautua uudelleen.
            token = sessionManager.refreshAccessToken()
            if (token.isNullOrBlank()) {
                _state.value = _state.value.copy(
                    syncError = "Kirjautuminen on vanhentunut – kirjaudu uudelleen",
                    pendingUpload = offlineQueue.count(),
                )
                return
            }
        }

        val engineState = engine.state.value
        val uploadHint = engineState.sensors.partialUploadHint()

        // Anturiroolit mukana: pilvi näyttää saman roolin verkko-UI:ssa heti,
        // kun rooli vaihtuu tässä sovelluksessa.
        val probeRoles = ProbeRoles.reports(
            probes = _state.value.testoProbes,
            roles = ProjectRequirements.forProject(currentProject(), _state.value.channelRoles),
            slots = _state.value.channelSlots,
            plan = _state.value.measurementPlan,
        )
        // Mittaus tallennetaan valittuun projektiin, jotta se löytyy
        // verkkokäyttöliittymästä myös silloin, kun selain ei ole auki.
        val projectId = _state.value.projectId

        // Jonon erät lähetetään järjestyksessä, kunnes jono tyhjenee tai
        // lähetys epäonnistuu. Verkkovirheessä odotetaan seuraavaa jaksoa.
        while (true) {
            val batch = offlineQueue.take(UPLOAD_BATCH)
            if (batch.isEmpty()) break
            var result = supabase.ingest(token, deviceKey, batch, probeRoles, projectId)
            if (result.isFailure &&
                SendRetryPolicy.shouldRetryImmediately(result.exceptionOrNull()) &&
                recoverFromSendFailure(result.exceptionOrNull())
            ) {
                // Istunto tai laiteavain oli vanhentunut - yritetään uudelleen.
                // Uudistettu istunto tallennettiin, joten token luetaan uudelleen.
                result = supabase.ingest(
                    deviceStore.accessToken() ?: token,
                    deviceStore.deviceKey() ?: deviceKey,
                    batch,
                    probeRoles,
                    projectId,
                )
            }

            result
                .onSuccess {
                    // Lähetetyt näytteet poistuvat jonosta.
                    offlineQueue.remove(batch.size)
                    _state.value = _state.value.copy(
                        pendingUpload = offlineQueue.count(),
                        lastSyncAt = Instant.now(),
                        syncError = null,
                        uploadHint = uploadHint,
                        cloudConnected = true,
                        lastShareAt = System.currentTimeMillis(),
                    )
                }
                .onFailure { error ->
                    // Jonko säilyy levyllä: näytteet eivät katoa, vaikka pilvi
                    // ei ole tavoitettavissa.
                    _state.value = _state.value.copy(
                        pendingUpload = offlineQueue.count(),
                        syncError = error.message ?: "Synkki epäonnistui",
                        uploadHint = uploadHint,
                    )
                }
            if (result.isFailure) break
        }

        // Tallennusjakson ulkopuolella lähetetään vain live-lukema: harvemmin
        // kuin tallennuksen aikana, eikä lukemia tallenneta projektiin.
        if (!recording && reading != null) {
            val now = System.currentTimeMillis()
            if (now - lastLiveAt >= LIVE_INTERVAL_MS) {
                lastLiveAt = now
                var live = supabase.ingest(token, deviceKey, listOf(reading), probeRoles, projectId, liveOnly = true)
                if (live.isFailure &&
                    SendRetryPolicy.shouldRetryImmediately(live.exceptionOrNull()) &&
                    recoverFromSendFailure(live.exceptionOrNull())
                ) {
                    live = supabase.ingest(
                        deviceStore.accessToken() ?: token,
                        deviceStore.deviceKey() ?: deviceKey,
                        listOf(reading),
                        probeRoles,
                        projectId,
                        liveOnly = true,
                    )
                }
                live
                    .onSuccess {
                        _state.value = _state.value.copy(
                            lastSyncAt = Instant.now(),
                            cloudConnected = true,
                            syncError = null,
                        )
                    }
                    .onFailure { error ->
                        _state.value = _state.value.copy(
                            syncError = error.message ?: "Live-lähetys epäonnistui",
                        )
                    }
            }
        }
    }

    /**
     * Muodostaa mittausnäytteen nykyisistä arvoista.
     *
     * Näyte tallennetaan ensin levylle, jotta se ei katoa, jos pilvi ei ole
     * tavoitettavissa.
     *
     * @return näyte, tai null jos näytettä ei voi muodostaa
     */
    private fun buildReading(): R1Reading? {
        val sample = engine.buildSample()
        val engineState = engine.state.value
        // Sähkömittari on yhdistetty, jos mittasalkku on yhteydessä, jos
        // Shelly-mittari luetaan lähiverkosta tai jos Testo on kytketty
        // sähkömittariksi ja antaa lukemia.
        val electricalConnected = _state.value.powerConnected ||
            _state.value.shellyConnected ||
            SensorStatus.electricalConnected(_state.value.channelRoles, engineState.sensors)
        // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät
        // kuulu ILP:n mittaukseen eivätkä lähetettävään näytteeseen.
        val ilp = currentProject()?.equipmentType == "air_to_air_hp"
        return R1Reading(
            sampleId = "${deviceIdentity.hardwareId}-${sample.recordedAt}",
            recordedAt = sample.recordedAt,
            payload = R1PayloadMapper.buildPayload(
                sensors = engineState.sensors,
                electricalPowerKw = engine.measuredPowerKw(engineState),
                supplyPhaseUsesThreeMeters = engineState.supplyPhase.usesThreeMeters,
                electricalPhaseEstimate = engine.electricalPhaseEstimate(engineState),
                charge = engineState.scale,
                evapCapacityKw = engineState.evapCapacityKw,
                condCapacityKw = engineState.condCapacityKw,
                statusFields = SensorStatus.buildStatusFields(
                    channelRoles = _state.value.channelRoles,
                    sensors = engineState.sensors,
                    electricalConnected = electricalConnected,
                    electricalEnabled = electricalConnected ||
                        engineState.electricalSource == ElectricalSource.Esp32 ||
                        engineState.electricalSource == ElectricalSource.Shelly,
                    ilp = ilp,
                    heatingMode = engineState.heatingMode,
                ) + mapOf(
                    "_status_operating_mode" to if (engineState.heatingMode) 1.0 else 0.0,
                    "_status_defrost" to if (engineState.defrosting) 1.0 else 0.0,
                ),
                electrical = engineState.electrical,
                electricalSource = engineState.electricalSource,
                electricalChannel = engine.measurementChannel(engineState),
                ilp = ilp,
            ),
            calculated = R1PayloadMapper.buildCalculated(engineState.cop),
        )
    }

    /**
     * Yrittää kerran palauttaa lähetyksen.
     *
     * Uusii istunnon ja tallentaa uudet tunnukset. Laitteen avain kierretään
     * uudelleen vain, jos palvelin hylkäsi sen (401) - muuten avain pysyy
     * ennallaan, koska `r1_register_device`-RPC vaihtaa avaimen joka kerta.
     *
     * @param error lähetyksen virhe
     * @return true, jos lähetystä voi yrittää uudelleen
     */
    private suspend fun recoverFromSendFailure(error: Throwable?): Boolean {
        // Istunto uudistetaan ja uudet tunnukset tallennetaan.
        val accessToken = sessionManager.refreshAccessToken() ?: return false

        // Laitteen avain hyljättiin: rekisteröidään laite uudelleen, jotta
        // saadaan uusi avain. Avain kiertyy vain virhetilanteessa.
        if (isDeviceKeyRejected(error)) {
            val profile = supabase.fetchProfile(accessToken).getOrNull()
            val registration = sessionManager.ensureDeviceRegistered(
                accessToken = accessToken,
                companyId = profile?.companyId,
                user = _state.value.userEmail,
                force = true,
            )
            if (registration.isFailure) {
                _state.value = _state.value.copy(deviceRegistered = false)
                return false
            }
            _state.value = _state.value.copy(deviceRegistered = true)
        }
        return true
    }

    /**
     * Onko palvelin hylännyt laitteen avaimen (401).
     *
     * Istunnon vanheneminen ei ole laitteen virhe: silloin avainta ei kierretä,
     * vaan uudistetaan käyttäjän tunnukset.
     */
    private fun isDeviceKeyRejected(error: Throwable?): Boolean {
        val exception = error as? SupabaseException ?: return false
        if (exception.kind == SupabaseErrorKind.Session) return false
        return exception.code == 401 && exception.kind == SupabaseErrorKind.DeviceKey
    }

    // ------------------------------------------------------------ sydänmentys

    /**
     * Lähettää sydämentyksen 45 sekunnin välein.
     *
     * Sydäntyksessä laite vain ilmoittaa olevansa käynnissä: mittauksia ei
     * tallenneta. Näin laitteen "viimeisin yhteys" pysyy tuoreena ja
     * verkko-UI näyttää laitteen yhdistettynä myös ilman mittausta.
     */
    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            while (isActive) {
                sendHeartbeat()
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    /**
     * Lähettää yhden sydämentyksen.
     *
     * Virhe näytetään vain, jos viesti muuttuu, jottei käyttäjän näytöllä
     * vilkkuvat ilmoitukset ärsytä.
     */
    private suspend fun sendHeartbeat() {
        if (!_state.value.loggedIn) return

        val deviceKey = deviceStore.deviceKey()
        if (deviceKey.isNullOrBlank()) {
            setHeartbeatError("Laite ei ole rekisteröity bc-smartappiin - kirjaudu uudelleen")
            return
        }

        // Palvelin vaatii käyttäjän tunnuksen myös sydäntykseen.
        val token = deviceStore.accessToken() ?: sessionManager.refreshAccessToken()
        if (token.isNullOrBlank()) {
            setHeartbeatError("Kirjaudu uudelleen sisään")
            return
        }

        val probeRoles = ProbeRoles.reports(
            probes = _state.value.testoProbes,
            roles = ProjectRequirements.forProject(currentProject(), _state.value.channelRoles),
            slots = _state.value.channelSlots,
            plan = _state.value.measurementPlan,
        )
        var result = supabase.sendHeartbeat(token, deviceKey, probeRoles)
        if (result.isFailure && recoverFromSendFailure(result.exceptionOrNull())) {
            // Istunto tai laiteavain oli vanhentunut - yritetään uudelleen.
            result = supabase.sendHeartbeat(
                deviceStore.accessToken() ?: token,
                deviceStore.deviceKey() ?: deviceKey,
                probeRoles,
            )
        }

        result
            .onSuccess {
                _state.value = _state.value.copy(
                    cloudConnected = true,
                    lastHeartbeatAt = Instant.now(),
                    heartbeatError = null,
                )
            }
            .onFailure { error ->
                setHeartbeatError(error.message ?: "Yhteys bc-smartappiin epäonnistui")
            }
    }

    /** Asettaa sydämentyksen virheen, jos viesti muuttui. */
    private fun setHeartbeatError(message: String) {
        val current = _state.value
        if (current.heartbeatError == message) return
        _state.value = current.copy(
            cloudConnected = false,
            heartbeatError = message,
        )
    }

    // --------------------------------------------------------- tietolähteet

    /** Käynnistää Testo Smart -kuuntelun ja ESP32 UDP -kuuntelun. */
    private fun observeSources() {
        // Testo Smart -sovelluksen HTTP-rajapinta.
        testo.start(viewModelScope)
        viewModelScope.launch {
            testo.state.collect { testoState ->
                when (testoState) {
                    is TestoHttpClient.State.Streaming -> {
                        // Onnistunut dataluku: yhteys on voimassa.
                        testoConnection.markDataReceived()
                        _state.value = _state.value.copy(
                            testoConnected = true,
                            testoHost = testoState.host,
                            testoProbes = testoState.data.probes,
                            testoTransport = testoState.transport.label,
                            testoAppVersion = testoState.data.appVersion,
                            testoSource = testo.hostSource.label,
                            testoError = null,
                            testoStatusText = testoConnection.status().text,
                        )
                        applyLiveData()
                    }
                    is TestoHttpClient.State.Failed -> {
                        // Yksittäinen virhe ei katkaise yhteyttä: tila ratkeaa
                        // viimeisimmän datan iän perusteella. Anturit pysyvät
                        // listassa, jotta käyttäjä näkee viimeisimmät arvot.
                        testoConnection.markFailure(
                            definitive = TestoConnectionState.isDefinitiveFailure(testoState.message),
                        )
                        _state.value = _state.value.copy(
                            testoError = testoState.message,
                            testoSource = testo.hostSource.label,
                            testoConnected = testoConnection.isConnected(),
                            testoStatusText = testoConnection.status().text,
                        )
                    }
                    else -> Unit
                }
            }
        }
        // Lähiverkosta löydetyt Testo Smart -sovellukset. Jos niitä on useita,
        // käyttäjä valitsee oikean, jottei mittaus peri väärän laitteen arvoja.
        viewModelScope.launch {
            testo.candidates.collect { candidates ->
                if (_state.value.testoCandidates != candidates) {
                    _state.value = _state.value.copy(testoCandidates = candidates)
                }
            }
        }

        // ESP32-mittasalkun sähkömittaus ja ESP32-paineanturit samassa portissa.
        powerMeter.start(viewModelScope)
        viewModelScope.launch {
            powerMeter.state.collect { powerState ->
                if (powerState is PowerMeterUdpClient.State.Connected) {
                    _state.value = _state.value.copy(powerConnected = true)
                    engine.updateElectrical(powerState.reading)
                    syncEngineState()
                } else if (powerState is PowerMeterUdpClient.State.Failed) {
                    _state.value = _state.value.copy(powerConnected = false)
                }
            }
        }
        viewModelScope.launch {
            powerMeter.pressure.collect { reading ->
                if (reading == null) return@collect
                lastEspPressure = reading
                publishPressures()
            }
        }
    }

    /** Asettaa painelähteen ja yhdistää lukemat uudelleen. */
    fun setPressureSource(value: PressureSource) {
        _state.value = _state.value.copy(pressureSource = value)
        viewModelScope.launch { deviceStore.setPressureSource(value.name) }
        publishPressures()
    }

    /**
     * Nollaa ESP32-paineanturit ilmanpaineessa.
     *
     * Komento lähtee sille laitteelle, josta painepaketit tulevat.
     * Hylätty nollaus ei muuta tallennettua korjausta.
     */
    fun zeroEspPressure() {
        if (_state.value.espZeroing) return
        val unixSeconds = System.currentTimeMillis() / 1000L
        _state.value = _state.value.copy(espZeroing = true, espZeroMessage = "Nollataan…")
        viewModelScope.launch {
            val ack = powerMeter.zeroPressure(unixSeconds)
            val message = when {
                ack == null -> "ESP32 ei vastannut"
                ack.rejected -> "Nollaus hylätty – anturi paineessa?"
                ack.ok -> null
                else -> "Nollaus epäonnistui"
            }
            if (ack != null && ack.ok) {
                lastEspPressure = lastEspPressure?.copy(
                    offsetLowBar = ack.offsetLowBar,
                    offsetHighBar = ack.offsetHighBar,
                    zeroed = true,
                    zeroAtEpochSeconds = ack.zeroAtEpochSeconds,
                )
                publishPressures()
            }
            _state.value = _state.value.copy(espZeroing = false, espZeroMessage = message)
        }
    }

    /**
     * Yhdistää Teston ja ESP32:n paineet ja lämpötilat ja päivittää mittauksen.
     *
     * Muut Testo-kentät säilyvät. Vanhentunut ESP32-paketti ei jää voimaan.
     */
    private fun publishPressures() {
        val current = _state.value
        val esp = freshEspPressure()
        val configured = PressureRelay.configuredRoles(
            probes = current.testoProbes,
            roles = current.channelRoles,
            slots = current.channelSlots,
            plan = current.measurementPlan,
        )
        val temperatureRoles = PressureRelay.configuredTemperatureRoles(
            probes = current.testoProbes,
            roles = current.channelRoles,
            slots = current.channelSlots,
            plan = current.measurementPlan,
        )
        val project = current.projects.firstOrNull { it.id == current.projectId }
        val ilpIndoorLayout = project?.equipmentType == "air_to_air_hp"
        val ilpIndoorCondenser = ilpIndoorLayout && current.heatingMode
        val evapSide = R1SideType.fromValue(project?.evapSideType)
        val condSide = R1SideType.fromValue(project?.condSideType)
        // Ilman projektia väliaine oletetaan nesteeksi, kuten muuallakin.
        val evapLiquid = project == null || ProjectRequirements.mediumInOutIsLiquid(evapSide)
        val evapAir = project != null && ProjectRequirements.mediumInOutIsAir(evapSide)
        val condLiquid = project == null || ProjectRequirements.mediumInOutIsLiquid(condSide)
        val condAir = project != null && ProjectRequirements.mediumInOutIsAir(condSide)
        val choice = PressureRelay.merge(
            testo = lastTestoSnapshot,
            configured = configured,
            source = current.pressureSource,
            espConnected = esp != null,
            espLowBarG = esp?.usableLowBarG,
            espHighBarG = esp?.usableHighBarG,
            temperatureRoles = temperatureRoles,
            espSuctionC = esp?.tSuctionC,
            espDischargeC = esp?.tDischargeC,
            espExpansionOutC = esp?.tExpansionOutC,
            espLiquidC = esp?.tLiquidC,
            espEvapInC = esp?.tEvapInC.takeIf { evapLiquid },
            espEvapOutC = esp?.tEvapOutC.takeIf { evapLiquid },
            espCondInC = esp?.tCondInC.takeIf { condLiquid },
            espCondOutC = esp?.tCondOutC.takeIf { condLiquid },
            // ILP:n T5/T6 ovat fyysisesti samat sisäyksikön ilman mittauspisteet.
            // Käyttötila vaihtaa lämmönvaihtimen roolin, ei antureiden paikkaa.
            espEvapAirInC = esp?.tEvapInC.takeIf { if (ilpIndoorLayout) !ilpIndoorCondenser else evapAir },
            espEvapAirOutC = esp?.tEvapOutC.takeIf { if (ilpIndoorLayout) !ilpIndoorCondenser else evapAir },
            espCondAirInC = (if (ilpIndoorLayout) esp?.tEvapInC else esp?.tCondInC)
                .takeIf { (ilpIndoorLayout && ilpIndoorCondenser) || (!ilpIndoorLayout && condAir) },
            espCondAirOutC = (if (ilpIndoorLayout) esp?.tEvapOutC else esp?.tCondOutC)
                .takeIf { (ilpIndoorLayout && ilpIndoorCondenser) || (!ilpIndoorLayout && condAir) },
        )
        engine.updateSensors(choice.sensors)
        _state.value = _state.value.copy(
            espPressure = esp,
            espPressureConnected = esp != null,
            lowPressureSource = choice.lowLabel,
            highPressureSource = choice.highLabel,
            suctionTempSource = choice.suctionLabel,
            dischargeTempSource = choice.dischargeLabel,
            expansionTempSource = choice.expansionLabel,
            liquidTempSource = choice.liquidLabel,
            evapInTempSource = choice.evapInLabel,
            evapOutTempSource = choice.evapOutLabel,
            condInTempSource = choice.condInLabel,
            condOutTempSource = choice.condOutLabel,
        )
        syncEngineState()
    }

    /** ESP32-paine on tuore, kun paketti on alle 15 sekuntia vanha. */
    private fun freshEspPressure(): Esp32Protocol.Esp32Pressure? {
        val reading = lastEspPressure ?: return null
        val age = System.currentTimeMillis() - reading.receivedAtMillis
        return reading.takeIf { age in 0..ESP_PRESSURE_STALE_MS }
    }

    /**
     * Muuntaa Testo Smart -datan mittausarvoiksi ja päivittää COP-laskennan.
     *
     * Anturien roolit valitsee käyttäjä; automaattinen arvaus perustuu siihen,
     * minkä tyyppinen kanava kyseessä on. Roolivalikot rajataan kanavan
     * tyypin mukaan, joten paineanturiin ei voi valita lämpötilaroolia.
     */
    private fun applyLiveData() {
        val current = _state.value
        val probes = current.testoProbes
        if (probes.isEmpty()) return

        val project = currentProject()
        val snapshot = SensorMapper.map(
            probes = probes,
            // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät
            // kuulu ILP:n mittaukseen.
            roles = ProjectRequirements.forProject(project, current.channelRoles),
            ducts = current.airDucts,
            slots = current.channelSlots,
            plan = current.measurementPlan,
        )
        val present = probes.flatMap { probe ->
            probe.channels.mapNotNull { channel ->
                if (!channel.hasValue) null
                else TestoChannelKeys.key(probe.serial, channel.name)
            }
        }.toSet()
        val known = probes.flatMap { probe ->
            probe.channels.map { TestoChannelKeys.key(probe.serial, it.name) }
        }.toSet()
        sensorLinks.observe(presentKeys = present, knownKeys = known)
        lastTestoSnapshot = snapshot
        publishPressures()
        recordReportPoint(_state.value.sensors, probes)
    }

    /** Kopioi moottorin arvot käyttöliittymän tilaan. */
    private fun syncEngineState() {
        val engineState = engine.state.value
        _state.value = _state.value.copy(
            sensors = engineState.sensors,
            manualSensors = engineState.manualSensors,
            projectSensors = engineState.projectSensors,
            effectiveSensors = engine.effectiveSensors(engineState),
            cop = engineState.cop,
            channelQuality = sensorLinks.snapshot(),
            evapCapacityKw = engineState.evapCapacityKw,
            condCapacityKw = engineState.condCapacityKw,
            evapCapacityMethod = engineState.evapCapacityMethod,
            condCapacityMethod = engineState.condCapacityMethod,
            sideCop = engineState.sideCop,
            condSideCop = engineState.condSideCop,
            heatingMode = engineState.heatingMode,
            defrosting = engineState.defrosting,
            ilpManualMode = engineState.manualIlpMode,
            ilpModeConfirmed = engineState.ilpModeConfirmed,
            electricalChannel = engine.measurementChannel(engineState),
            effectivePowerKw = engine.effectivePowerKw(engineState, engineState.sensors),
            electrical = engineState.electrical,
            scale = engineState.scale,
            history = engine.history.points(),
            analysis = currentAnalysis(),
        )
    }

    // ------------------------------------------------------------- raportit

    /** Vaihdaa raportin tyyppiä. */
    fun setReportKind(kind: ReportKind) {
        _state.value = _state.value.copy(
            report = _state.value.report.copy(kind = kind, result = null),
        )
    }

    /** Asettaa raportin rajat. */
    fun setReportConfig(config: ReportConfig) {
        _state.value = _state.value.copy(report = _state.value.report.copy(config = config))
    }

    /** Valitsee raportin painekanavan. */
    fun setReportSource(key: String?) {
        _state.value = _state.value.copy(report = _state.value.report.copy(sourceKey = key))
    }

    /** Aloittaa tyhjennys- tai tiiveyskoe-mittauksen. */
    fun startReport() {
        val report = _state.value.report
        _state.value = _state.value.copy(
            report = report.copy(
                recording = true,
                startedAtMillis = System.currentTimeMillis(),
                points = emptyList(),
                result = null,
                lastSavedPath = null,
            ),
        )
    }

    /** Lopettaa raporttimittauksen ja arvioi tuloksen. */
    fun stopReport() {
        val report = _state.value.report
        if (!report.recording) return
        val result = ReportCalculator.evaluate(report.kind, report.points, report.config)
        _state.value = _state.value.copy(
            report = report.copy(recording = false, result = result),
        )
    }

    /** Tallentaa raportin laitteelle. */
    fun saveReport() {
        val report = _state.value.report
        val points = report.points
        if (points.size < 2) return
        val result = report.result
            ?: ReportCalculator.evaluate(report.kind, points, report.config)
        val startedAt = report.startedAtMillis ?: System.currentTimeMillis()
        val serviceReport = ServiceReport(
            id = UUID.randomUUID().toString(),
            kind = report.kind,
            title = "${report.kind.label}raportti",
            customer = report.config.customer,
            device = report.config.device,
            startedAtMillis = startedAt,
            durationMillis = (points.last().tMillis - points.first().tMillis).coerceAtLeast(0L),
            config = report.config,
            points = points,
            result = result,
        )
        reportStore.save(serviceReport)
        _state.value = _state.value.copy(
            report = _state.value.report.copy(
                result = result,
                saved = reportStore.list(),
                lastSavedPath = serviceReport.id,
            ),
        )
    }

    /** Poistaa tallennetun raportin. */
    fun deleteReport(id: String) {
        reportStore.delete(id)
        _state.value = _state.value.copy(report = _state.value.report.copy(saved = reportStore.list()))
    }

    /** Lukee tallennetut raportit levyltä. */
    fun refreshReports() {
        _state.value = _state.value.copy(report = _state.value.report.copy(saved = reportStore.list()))
    }

    /** Kirjoittaa raportin PDF-tiedostoksi ja palauttaa sen. */
    fun exportReportPdf(report: ServiceReport): java.io.File =
        fi.remonttireitti.r1.report.ReportPdf.write(context, report, deviceIdentity.hardwareId)

    /**
     * Lisää mittauspisteen käynnissä olevaan raporttiin.
     *
     * @param snapshot anturien viimeisin lukema
     * @param probes Testo Smart -anturit
     */
    private fun recordReportPoint(
        snapshot: SensorSnapshot,
        probes: List<TestoLiveParser.ProbeChannel>,
    ) {
        val report = _state.value.report
        if (!report.recording) return

        val now = System.currentTimeMillis()
        val last = report.points.lastOrNull()
        if (last != null && now - last.tMillis < REPORT_POINT_INTERVAL_MS) return

        val pressureG = snapshot.vacuumBarG
            ?: snapshot.pLowBarG
            ?: snapshot.pHighBarG
            ?: return
        val temperature = probes.asSequence()
            .flatMap { it.channels.asSequence() }
            .firstOrNull { it.kind == fi.remonttireitti.r1.testo.ChannelKind.Temperature }
            ?.value

        val point = ReportPoint(
            tMillis = now,
            pressureBarG = pressureG,
            pressureBarAbs = pressureG + report.config.atmosphereBar,
            temperatureC = temperature,
        )
        _state.value = _state.value.copy(
            report = _state.value.report.copy(points = _state.value.report.points + point),
        )
    }

    /**
     * Sovelluksen aloitus.
     *
     * Tämä lohko on tarkoituksella classin lopussa. Kotlin alustaa
     * propertyt määrittelyjärjestyksessä, ja aloitus toimii
     * `Dispatchers.Main.immediate`illa eli käynnistyksen yhteydessä
     * synkronisesti. Jos lohko olisi aiemmassa, `sessionManager` olisi
     * vielä `null` ja istunnon palautus kaatuisi.
     */
    init {
        // Pilviyhteyden paluu hakee projektit uudelleen. Käynnistys ilman
        // SIM-korttia jätti listan tyhjäksi, vaikka yhteys palasi myöhemmin.
        viewModelScope.launch {
            _state
                .map { it.loggedIn && it.cloudConnected }
                .distinctUntilChanged()
                .collect { connected ->
                    if (connected) refreshProjectsNow()
                }
        }

        _state.value = _state.value.copy(
            // Edellisellä käyttökerralla tallentuneet näytteet näytetään
            // heti: ne lähetetään, kun yhteys palvelimeen palautuu.
            pendingUpload = offlineQueue.count(),
        )

        // Päivityksen tarkistus heti käynnistyksestä: se tehdään hiljaa eikä
        // se estä mittausta. Tarkistus ei vaadi kirjautumista, joten uusi
        // versio näkyy heti, kun sovellus avataan.
        scheduleUpdateCheck()

        // Etukäteispalvelun ilmoitus seuraa tilaa: yhteys pilveen ja
        // jonossa olevat näytteet. Päivitys tehdään vain tarvittaessa.
        viewModelScope.launch {
            _state.distinctUntilChangedBy { Triple(it.measuring, it.cloudConnected, it.pendingUpload) }
                .collect { publishKeepAliveStatus() }
        }

        viewModelScope.launch {
            properties
            restoreSession()
            restoreTestoSource()
            restoreChannelRoles()
            restoreChannelSlots()
            restoreThemeMode()
            restoreShelly()
            restorePressureSource()
            // Sähkökatkon jälkeen käynnissä ollut tallennusjakso
            // palautetaan, jotta mittaus jatkuu katkaisematta.
            restoreRecordingSession()
            observeSources()
            startStatusLoop()
            startAssessmentLoop()
            refreshReports()
            _state.value = _state.value.copy(loading = false)
        }
    }

    override fun onCleared() {
        testo.stop()
        powerMeter.stop()
        stopShellyPolling()
        restoreRetryJob?.cancel()
        super.onCleared()
    }

    companion object {
        /** Synkkausväli millisekunteina. */
        private const val SYNC_INTERVAL_MS = 10_000L

        /** Live-lähetyksen väli tallennusjakson ulkopuolella. */
        private const val LIVE_INTERVAL_MS = 3_000L

        /** Shelly-mittarin lukemisen väli millisekunteina. */
        private const val SHELLY_POLL_INTERVAL_MS = 1_000L

    /** Yhdellä lähetyksellä lähetettävien näytteiden määrä. */
    private const val UPLOAD_BATCH = 100

        /** Raporttipisteiden minimiväli millisekunteina. */
        private const val REPORT_POINT_INTERVAL_MS = 1_000L

        /** Historiapisteiden väli millisekunteina. */
        private const val HISTORY_INTERVAL_MS = 2_000L

        /** Yhteyden tilan päivitysväli millisekunteina. */
        private const val STATUS_INTERVAL_MS = 1_000L

        /** ESP32-paine katsotaan katkenneeksi, kun pakettia ei ole tullut näin pitkään aikaan. */
        private const val ESP_PRESSURE_STALE_MS = 15_000L

        /** Automaattisen päivityksen tarkistuksen viive millisekunteina. */
        private const val UPDATE_CHECK_DELAY_MS = 2_000L

        /** Viimeisen lähetyksen jälkeen laite jakaa tietoja näin pitkään. */
        private const val SHARE_WINDOW_MS = 120_000L

        /** Sydämentyksen väli millisekunteina. */
        private const val HEARTBEAT_INTERVAL_MS = 45_000L

        /** Projektien haku etualalla. */
        private const val PROJECT_REFRESH_INTERVAL_MS = 120_000L

        /** Analyysin haun väli palvelimelta millisekunteina. */
        private const val ASSESSMENT_INTERVAL_MS = 10_000L

        /**
         * Tallennusjakson palautuksen uusintayritysten määrä.
         *
         * 120 kertaa 30 sekunnin välein eli tunnin ajan. 4G-verkko saattaa
         * tulla takaisin hitaasti sähkökatkon jälkeen, eikä laite saa jäädä
         * odottamaan käyttäjää.
         */
        private const val RESTORE_RETRY_COUNT = 120

        /** Tallennusjakson palautuksen uusintayrityksen viive millisekunteina. */
        private const val RESTORE_RETRY_DELAY_MS = 30_000L
    }
}
