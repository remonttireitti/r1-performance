package fi.remonttireitti.r1.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
import fi.remonttireitti.r1.cop.RefrigerantTables
import fi.remonttireitti.r1.store.DeviceStore
import fi.remonttireitti.r1.data.R1PayloadMapper
import fi.remonttireitti.r1.data.R1Reading
import fi.remonttireitti.r1.data.SupabaseClient
import fi.remonttireitti.r1.device.DeviceIdentity
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.MeasurementEngine
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.power.PowerMeterUdpClient
import fi.remonttireitti.r1.testo.TestoHttpClient
import fi.remonttireitti.r1.testo.TestoLiveParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/** Anturin rooli kylmäpiirissä. */
enum class ProbeRole(val label: String) {
    LowPressure("Matalapaine"),
    HighPressure("Korkeapaine"),
    SuctionTemperature("Imukaasun lämpötila"),
    DischargeTemperature("Kuumakaasun lämpötila"),
    LiquidTemperature("Nestelinjan lämpötila"),
    ;

    companion object {
        fun fromName(value: String?): ProbeRole =
            entries.firstOrNull { it.name == value } ?: LowPressure
    }
}

/** Käyttöliittymän tila. */
data class AppState(
    val loading: Boolean = true,
    val loggedIn: Boolean = false,
    val userEmail: String? = null,
    val error: String? = null,

    /** Testo Smart -yhteyden tila. */
    val testoConnected: Boolean = false,
    val testoHost: String? = null,
    val testoProbes: List<TestoLiveParser.ProbeChannel> = emptyList(),

    /** Mistä kanavasta data tuli (HTTP / broadcast). */
    val testoTransport: String? = null,

    /** Testo Smart -sovelluksen versio. */
    val testoAppVersion: String? = null,

    /** Miten palvelimen osoite on saatu. */
    val testoSource: String = "Ei yhteyttä",

    /** Käsin annettu IP-osoite. */
    val testoManualHost: String? = null,

    /** Testo Smart -yhteyden virhe. */
    val testoError: String? = null,

    /** ESP32-mittasalkun yhteyden tila. */
    val powerConnected: Boolean = false,

    /** Anturien roolien jako sarjanumeron mukaan. */
    val probeRoles: Map<String, ProbeRole> = emptyMap(),

    /** R1-laitteen tyyppi (ilma-vesi / vesi-vesi). */
    val deviceType: DeviceType = DeviceType.AirToWater,

    /** Kompressorin sähkösyöttö: 1 vaihe tai 3 vaihe. */
    val supplyPhase: SupplyPhase = SupplyPhase.ThreePhase,

    /** Kylmäaine. */
    val refrigerant: String = "R410A",

    /** Aktiivisen mittauksen tila. */
    val measuring: Boolean = false,
    val sensors: SensorSnapshot = SensorSnapshot(),
    val cop: CopCalculator.Result? = null,
    val pendingUpload: Int = 0,
    val lastSyncAt: Instant? = null,
    val syncError: String? = null,

    /** Laitteen tunnukset (näytetään käyttöliittymässä). */
    val hardwareId: String = "",
    val deviceName: String = "",
)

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
 * Testo Smart -sovellus pyörittää yleensä **samalla tabletilla** kuin R1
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
) : ViewModel() {

    private val _state = MutableStateFlow(
        AppState(
            hardwareId = deviceIdentity.hardwareId,
            deviceName = deviceIdentity.displayName,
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

    /** ESP32-mittasalkun UDP-asiakas. */
    val powerMeter = PowerMeterUdpClient()

    private val properties: RefrigerantProperties by lazy {
        RefrigerantProperties(RefrigerantTableLoader.load(context))
    }

    /** Mittausmoottori (laskenta ja näytteen muodostus). */
    val engine = MeasurementEngine(CopCalculator(properties))

    private var syncJob: Job? = null
    private var sensorJob: Job? = null

    init {
        viewModelScope.launch {
            properties
            restoreSession()
            restoreTestoSource()
            observeSources()
            _state.value = _state.value.copy(loading = false)
        }
    }

    // ---------------------------------------------------------------- sessio

    private suspend fun restoreSession() {
        val token = deviceStore.accessToken()
        if (token == null) {
            _state.value = _state.value.copy(loggedIn = false, loading = false)
            return
        }
        val email = deviceStore.email.let { flow ->
            var value: String? = null
            flow.collect { value = it; return@collect }
            value
        }
        _state.value = _state.value.copy(loggedIn = true, userEmail = email)
        ensureDeviceRegistered(token)
    }

    /**
     * Kirjautuu bc-smartappiin ja rekisteröi tabletin laiterekisteriin.
     */
    fun login(email: String, password: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            supabase.signIn(email, password)
                .onSuccess { auth ->
                    deviceStore.saveAuth(email, auth)
                    _state.value = _state.value.copy(
                        loading = false,
                        loggedIn = true,
                        userEmail = email,
                    )
                    val profile = supabase.fetchProfile(auth.accessToken).getOrNull()
                    val companyId = profile?.companyId
                    if (companyId != null) {
                        ensureDeviceRegistered(auth.accessToken, companyId)
                    }
                }
                .onFailure { error ->
                    _state.value = _state.value.copy(
                        loading = false,
                        error = error.message ?: "Kirjautuminen epäonnistui",
                    )
                }
        }
    }

    /** Kirjaudu ulos. */
    fun logout() {
        viewModelScope.launch {
            deviceStore.clearAuth()
            _state.value = AppState(
                hardwareId = deviceIdentity.hardwareId,
                deviceName = deviceIdentity.displayName,
                loading = false,
            )
        }
    }

    /**
     * Varmistaa, että tabletti on rekisteröity bc-smartappin
     * `r1_devices`-rekisteriin.
     */
    private suspend fun ensureDeviceRegistered(
        accessToken: String,
        companyId: String? = null,
    ) {
        val company = companyId ?: supabase.fetchProfile(accessToken).getOrNull()?.companyId
        if (company == null) {
            _state.value = _state.value.copy(
                error = "Käyttäjällä ei ole yritystä. Laitteen rekisteröinti vaatii yrityksen.",
            )
            return
        }
        supabase.ensureDeviceRegistered(accessToken, company, deviceIdentity.displayName)
            .onSuccess { registration ->
                deviceStore.saveDevice(registration)
                _state.value = _state.value.copy(error = null)
            }
            .onFailure { error ->
                _state.value = _state.value.copy(
                    error = error.message ?: "Laitteen rekisteröinti epäonnistui",
                )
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

    /** Asettaa anturin roolin. */
    fun setProbeRole(serial: String, role: ProbeRole) {
        val roles = _state.value.probeRoles.toMutableMap()
        // Rooli on yksinomainen: toinen anturi samalla roolilla menettää sen.
        roles.entries.removeAll { it.value == role && it.key != serial }
        roles[serial] = role
        _state.value = _state.value.copy(probeRoles = roles)
        applyLiveData()
    }

    /** Asettaa kylmäaineen. */
    fun setRefrigerant(value: String) {
        engine.setRefrigerant(value)
        _state.value = _state.value.copy(refrigerant = value)
    }

    /** Asettaa laitteen tyypin. */
    fun setDeviceType(value: DeviceType) {
        engine.setDeviceType(value)
        _state.value = _state.value.copy(deviceType = value)
    }

    /** Asettaa kompressorin sähkösyötön. */
    fun setSupplyPhase(value: SupplyPhase) {
        engine.setSupplyPhase(value)
        _state.value = _state.value.copy(supplyPhase = value)
    }

    /** Asettaa kompressorin (EN12900-kertoimilla tai pyyhkäisytilavuudella). */
    fun setCompressor(compressor: fi.remonttireitti.r1.compressor.Compressor?) {
        engine.setCompressor(compressor)
    }

    /** Asettaa yleistilan pyyhkäisytilavuuden (m3/h). */
    fun setGenericDisplacement(value: Double?) {
        engine.setGenericDisplacement(value)
    }

    // ------------------------------------------------------------- mittaus

    /** Käynnistää mittauksen. */
    fun startMeasurement() {
        _state.value = _state.value.copy(measuring = true)
        engine.setRunning(true)
        startSyncLoop()
    }

    /** Pysäyttää mittauksen. */
    fun stopMeasurement() {
        _state.value = _state.value.copy(measuring = false)
        engine.setRunning(false)
        syncJob?.cancel()
        syncJob = null
        viewModelScope.launch { flushPending() }
    }

    // ------------------------------------------------------------- synkki

    /**
     * Synkronoi mittaukset bc-smartappiin.
     *
     * Näytteet lähetetään ryhmittäin, jotta 24 h mittaus ei tuota
     * tuhansia yksittäisiä pyyntöjä.
     */
    private fun startSyncLoop() {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            while (true) {
                flushPending()
                delay(SYNC_INTERVAL_MS)
            }
        }
    }

    /** Lähettää jonossa olevat näytteet. */
    private suspend fun flushPending() {
        val deviceKey = deviceStore.deviceKey() ?: return
        val token = deviceStore.accessToken() ?: return

        val sample = engine.buildSample() ?: return
        val reading = R1Reading(
            sampleId = "${deviceIdentity.hardwareId}-${sample.recordedAt}",
            recordedAt = sample.recordedAt,
            payload = R1PayloadMapper.buildPayload(
                sensors = engine.state.value.sensors,
                electricalPowerKw = engine.state.value.electrical?.let {
                    it.effectivePowerKw(engine.state.value.supplyPhase.usesThreeMeters)
                },
                supplyPhaseUsesThreeMeters = engine.state.value.supplyPhase.usesThreeMeters,
            ),
            calculated = R1PayloadMapper.buildCalculated(engine.state.value.cop),
        )

        var result = supabase.ingest(deviceKey, listOf(reading))
        if (result.isFailure && refreshDeviceRegistration()) {
            // Istunto tai laiteavain oli vanhentunut - yritetään uudelleen.
            result = supabase.ingest(deviceStore.deviceKey() ?: deviceKey, listOf(reading))
        }

        result
            .onSuccess {
                _state.value = _state.value.copy(
                    pendingUpload = 0,
                    lastSyncAt = Instant.now(),
                    syncError = null,
                )
            }
            .onFailure { error ->
                _state.value = _state.value.copy(
                    pendingUpload = _state.value.pendingUpload + 1,
                    syncError = error.message ?: "Synkki epäonnistui",
                )
            }
    }

    /**
     * Uusii istunnon ja laitteen avaimen.
     *
     * Supasen access token vanhenee tunnin kuluttua ja laitteen avain voi
     * vaihtua, joten tabletti uusii tunnukset itse - käyttäjän ei tarvitse
     * kirjautua uudelleen.
     *
     * @return true, jos laite on nyt käyttökunnossa
     */
    private suspend fun refreshDeviceRegistration(): Boolean {
        val refreshToken = deviceStore.refreshToken() ?: return false
        val session = supabase.refreshSession(refreshToken).getOrNull() ?: return false
        deviceStore.saveTokens(session)

        val profile = supabase.fetchProfile(session.accessToken).getOrNull() ?: return false
        val companyId = profile.companyId ?: return false
        val registration = supabase.ensureDeviceRegistered(
            accessToken = session.accessToken,
            companyId = companyId,
            name = deviceIdentity.displayName,
        ).getOrNull() ?: return false

        deviceStore.saveDevice(registration)
        return true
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
                        _state.value = _state.value.copy(
                            testoConnected = true,
                            testoHost = testoState.host,
                            testoProbes = testoState.data.probes,
                            testoTransport = testoState.transport.label,
                            testoAppVersion = testoState.data.appVersion,
                            testoSource = testo.hostSource.label,
                            testoError = null,
                            error = null,
                        )
                        applyLiveData()
                    }
                    is TestoHttpClient.State.Failed -> {
                        _state.value = _state.value.copy(
                            testoConnected = false,
                            testoError = testoState.message,
                            testoSource = testo.hostSource.label,
                        )
                    }
                    else -> Unit
                }
            }
        }

        // ESP32-mittasalkun sähkömittaus.
        powerMeter.start(viewModelScope)
        viewModelScope.launch {
            powerMeter.state.collect { powerState ->
                if (powerState is PowerMeterUdpClient.State.Connected) {
                    _state.value = _state.value.copy(powerConnected = true)
                    engine.updateElectrical(powerState.reading)
                } else if (powerState is PowerMeterUdpClient.State.Failed) {
                    _state.value = _state.value.copy(powerConnected = false)
                }
            }
        }
    }
    /**
     * Muuntaa Testo Smart -datan mittausarvoiksi ja päivittää COP-laskennan.
     *
     * Anturien roolit valitsee käyttäjä; automaattinen arvaus perustuu siihen,
     * minkä tyyppinen anturi kyseessä on.
     */
    private fun applyLiveData() {
        val current = _state.value
        val probes = current.testoProbes
        if (probes.isEmpty()) return

        var lowPressure: Double? = null
        var highPressure: Double? = null
        var suction: Double? = null
        var discharge: Double? = null
        var liquid: Double? = null
        var battery: Double? = null

        for (probe in probes) {
            val role = current.probeRoles[probe.serial] ?: guessRole(probe)
            val temperature = TestoLiveParser.temperatureC(probe)
            val pressure = TestoLiveParser.pressureBarG(probe)
            battery = battery ?: TestoLiveParser.batteryPct(probe)

            when (role) {
                ProbeRole.LowPressure -> lowPressure = pressure
                ProbeRole.HighPressure -> highPressure = pressure
                ProbeRole.SuctionTemperature -> suction = temperature
                ProbeRole.DischargeTemperature -> discharge = temperature
                ProbeRole.LiquidTemperature -> liquid = temperature
                null -> Unit
            }
        }

        val snapshot = SensorSnapshot(
            pLowBarG = lowPressure,
            pHighBarG = highPressure,
            tSuctionC = suction,
            tDischargeC = discharge,
            tLiquidC = liquid,
            batteryPct = battery,
        )
        engine.updateSensors(snapshot)
        _state.value = _state.value.copy(sensors = snapshot, cop = engine.state.value.cop)
    }

    /**
     * Arvaa anturin roolin sen tyypin perusteella.
     *
     * Painonanturit: 549i (korkea) ja 510i/405i (matala). Lämpötila-anturit
     * (115i) jaetaan käyttäjän valinnan mukaan.
     */
    private fun guessRole(probe: TestoLiveParser.ProbeChannel): ProbeRole? {
        if (probe.isPressureProbe) {
            return if (probe.deviceId.contains("549")) {
                ProbeRole.HighPressure
            } else {
                ProbeRole.LowPressure
            }
        }
        return null
    }

    override fun onCleared() {
        testo.stop()
        powerMeter.stop()
        super.onCleared()
    }

    companion object {
        /** Synkkausväli millisekunteina. */
        private const val SYNC_INTERVAL_MS = 10_000L
    }
}
