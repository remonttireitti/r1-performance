package fi.remonttireitti.r1.legacy

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Anturin rooli kylmäpiirissä.
 *
 * Sama roolimalli kuin modernissa versiossa, jotta molemmit raporttoivat
 * samat luvut bc-smartappiin.
 */
enum class ProbeRole(val label: String) {
    LowPressure("Matalapaine"),
    HighPressure("Korkeapaine"),
    SuctionTemperature("Imukaasu"),
    DischargeTemperature("Kuumakaasu"),
    LiquidTemperature("Nestelinja"),
    ;

    companion object {
        fun fromName(value: String?): ProbeRole =
            entries.firstOrNull { it.name == value } ?: LowPressure
    }
}

/**
 * R1 Mittari -legacyversio vanhoille Android-laitteille (Galaxy Tab 3,
 * Android 4.4).
 *
 * Toimintaperiaate on sama kuin modernissa versiossa:
 *  1. Testo Smart -sovelluksen arvot luetaan lähiverkosta (HTTP :54000).
 *  2. ESP32-mittasalkun sähköteho luetaan UDP:llä (:47811).
 *  3. COP lasketaan kylmäpiirin entalpiasta.
 *  4. Näyte synkronoidaan bc-smartappiin (Supabase).
 *
 * Erot moderniin versioon: ei Composea eikä AndroidX:ää, ja tallennus
 * tehdään SharedPreferencesilla.
 */
class MainActivity : Activity() {

    private lateinit var prefs: LegacyPrefs
    private lateinit var deviceIdentity: DeviceIdentity
    private lateinit var supabase: SupabaseClient

    private var engine: MeasurementEngine? = null

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())

    private val testo = TestoHttpClient(this) { host -> prefs.lastTestoHost = host }
    private val powerMeter = PowerMeterUdpClient()

    private var syncJob: Job? = null
    private var measuring = false

    /** Anturien roolit sarjanumeron mukaan. */
    private val probeRoles = mutableMapOf<String, ProbeRole>()

    // ------------------------------------------------------------ näkymät

    private lateinit var loginPanel: LinearLayout
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var loginStatus: TextView
    private lateinit var testoHostInput: EditText
    private lateinit var testoStatus: TextView
    private lateinit var powerStatus: TextView
    private lateinit var syncStatus: TextView
    private lateinit var deviceInfo: TextView
    private lateinit var copValue: TextView
    private lateinit var coolingValue: TextView
    private lateinit var electricalValue: TextView
    private lateinit var massFlowValue: TextView
    private lateinit var superheatValue: TextView
    private lateinit var warnings: TextView
    private lateinit var startButton: Button
    private lateinit var probeContainer: LinearLayout
    private lateinit var probeHint: TextView

    // ------------------------------------------------------------ elinkaari

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LegacyPrefs(this)
        deviceIdentity = DeviceIdentity(this)
        supabase = SupabaseClient(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            deviceIdentity = deviceIdentity,
        )

        bindViews()
        restoreState()
        buildEngine()
    }

    private fun bindViews() {
        loginPanel = findViewById(R.id.loginPanel)
        emailInput = findViewById(R.id.emailInput)
        passwordInput = findViewById(R.id.passwordInput)
        loginStatus = findViewById(R.id.loginStatus)
        testoHostInput = findViewById(R.id.testoHostInput)
        testoStatus = findViewById(R.id.testoStatus)
        powerStatus = findViewById(R.id.powerStatus)
        syncStatus = findViewById(R.id.syncStatus)
        deviceInfo = findViewById(R.id.deviceInfo)
        copValue = findViewById(R.id.copValue)
        coolingValue = findViewById(R.id.coolingValue)
        electricalValue = findViewById(R.id.electricalValue)
        massFlowValue = findViewById(R.id.massFlowValue)
        superheatValue = findViewById(R.id.superheatValue)
        warnings = findViewById(R.id.warnings)
        startButton = findViewById(R.id.startButton)
        probeContainer = findViewById(R.id.probeContainer)
        probeHint = findViewById(R.id.probeHint)

        findViewById<Button>(R.id.loginButton).setOnClickListener { login() }
        findViewById<Button>(R.id.testoConnectButton).setOnClickListener {
            prefs.testoHost = testoHostInput.text.toString().trim()
            testo.setManualHost(prefs.testoHost)
            refreshStatus()
        }
        findViewById<Button>(R.id.testoAutoButton).setOnClickListener {
            prefs.testoHost = null
            testoHostInput.setText("")
            testo.setManualHost(null)
            refreshStatus()
        }
        startButton.setOnClickListener {
            if (measuring) stopMeasurement() else startMeasurement()
        }
    }

    /** Palauttaa tallennetut tiedot ja asettaa käyttöliittymän tilan. */
    private fun restoreState() {
        emailInput.setText(prefs.email.orEmpty())
        testoHostInput.setText(prefs.testoHost.orEmpty())

        testo.setManualHost(prefs.testoHost)
        testo.setRestoredHost(prefs.lastTestoHost)

        deviceInfo.text = "${deviceIdentity.displayName}\n${deviceIdentity.hardwareId}"

        val loggedIn = !prefs.accessToken.isNullOrBlank()
        loginPanel.visibility = if (loggedIn) View.GONE else View.VISIBLE
        loginStatus.text = if (loggedIn) {
            "Kirjautuneena: ${prefs.email}"
        } else {
            "Kirjaudu bc-smartappiin"
        }

        if (loggedIn) ensureSession()
    }

    /**
     * Varmistaa, että tallennettu istunto on voimassa.
     *
     * Access token vanhenee tunnin kuluttua, joten se uusitaan
     * refresh tokenilla ilman käyttäjän toimia - kirjautumisnäkymää ei
     * tarvitse avata uudelleen.
     */
    private fun ensureSession() {
        val token = prefs.accessToken ?: return
        scope.launch {
            if (supabase.fetchProfile(token).isSuccess) {
                loginPanel.visibility = View.GONE
                return@launch
            }
            if (refreshDeviceKey()) {
                loginPanel.visibility = View.GONE
                loginStatus.text = "Kirjautuneena: ${prefs.email}"
            } else {
                prefs.clearAuth()
                loginPanel.visibility = View.VISIBLE
                loginStatus.text = "Istunto vanhentui - kirjaudu uudelleen"
            }
        }
    }

    /**
     * Uusii istunnon ja laitteen avaimen.
     *
     * @return true, jos laite on nyt rekisteröity ja käyttökunnossa
     */
    private suspend fun refreshDeviceKey(): Boolean {
        val refresh = prefs.refreshToken ?: return false
        val session = supabase.refreshSession(refresh).getOrNull() ?: return false
        prefs.accessToken = session.accessToken
        prefs.refreshToken = session.refreshToken

        val profile = supabase.fetchProfile(session.accessToken).getOrNull() ?: return false
        val companyId = profile.companyId ?: return false
        val registration = supabase.ensureDeviceRegistered(
            accessToken = session.accessToken,
            companyId = companyId,
            name = deviceIdentity.displayName,
        ).getOrNull() ?: return false

        prefs.deviceKey = registration.deviceKey
        prefs.deviceId = registration.deviceId
        return true
    }

    /** Luo mittausmoottorin (taulukot ladataan assetsista). */
    private fun buildEngine() {
        scope.launch {
            val tables = withContext(Dispatchers.Default) {
                RefrigerantTableLoader.load(this@MainActivity)
            }
            val created = MeasurementEngine(
                CopCalculator(RefrigerantProperties(tables)),
            )
            created.setRefrigerant(prefs.refrigerant)
            created.setDeviceType(DeviceType.AirToWater)
            created.setSupplyPhase(SupplyPhase.fromName(prefs.supplyPhaseName))
            engine = created
            startSources()
            refreshStatus()
        }
    }

    /** Käynnistää Testo Smart -kuuntelun ja ESP32-kuuntelun. */
    private fun startSources() {
        testo.start(scope)
        powerMeter.start(scope)

        scope.launch {
            testo.state.collect { state ->
                when (state) {
                    is TestoHttpClient.State.Streaming -> {
                        renderProbes(state.data.probes)
                        applyLiveData()
                    }
                    else -> Unit
                }
                refreshStatus()
            }
        }

        scope.launch {
            powerMeter.state.collect { state ->
                if (state is PowerMeterUdpClient.State.Connected) {
                    engine?.updateElectrical(state.reading)
                }
                refreshStatus()
            }
        }

        // Käyttöliittymän päivitys kerran sekunnissa.
        handler.post(updateTask)
    }

    private val updateTask = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(updateTask)
        testo.stop()
        powerMeter.stop()
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------ kirjautuminen

    private fun login() {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()
        if (email.isEmpty() || password.isEmpty()) {
            loginStatus.text = "Anna sähköposti ja salasana"
            return
        }

        loginStatus.text = "Kirjaudutaan..."
        scope.launch {
            supabase.signIn(email, password)
                .onSuccess { auth ->
                    prefs.accessToken = auth.accessToken
                    prefs.refreshToken = auth.refreshToken
                    prefs.email = email
                    passwordInput.setText("")
                    registerDevice(auth.accessToken)
                }
                .onFailure { error ->
                    loginStatus.text = error.message ?: "Kirjautuminen epäonnistui"
                }
        }
    }

    /** Rekisteröi tabletin bc-smartappin `r1_devices`-rekisteriin. */
    private fun registerDevice(accessToken: String) {
        scope.launch {
            val profile = supabase.fetchProfile(accessToken).getOrNull()
            val companyId = profile?.companyId
            if (companyId == null) {
                loginStatus.text = "Käyttäjällä ei ole yritystä - laitteen rekisteröinti vaatii yrityksen."
                return@launch
            }

            supabase.ensureDeviceRegistered(accessToken, companyId, deviceIdentity.displayName)
                .onSuccess { registration ->
                    prefs.deviceKey = registration.deviceKey
                    prefs.deviceId = registration.deviceId
                    loginPanel.visibility = View.GONE
                    loginStatus.text = "Kirjautuneena: ${prefs.email}"
                    refreshStatus()
                }
                .onFailure { error ->
                    loginStatus.text = error.message ?: "Laitteen rekisteröinti epäonnistui"
                }
        }
    }

    // ------------------------------------------------------------ mittaus

    private fun startMeasurement() {
        measuring = true
        engine?.setRunning(true)
        startButton.text = "Pysäytä mittaus"
        startSyncLoop()
        refreshStatus()
    }

    private fun stopMeasurement() {
        measuring = false
        engine?.setRunning(false)
        startButton.text = "Aloita mittaus"
        syncJob?.cancel()
        syncJob = null
        flushSample()
        refreshStatus()
    }

    /** Lähettää näytteet bc-smartappiin kymmenen sekunnin välein. */
    private fun startSyncLoop() {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive) {
                flushSample()
                delay(SYNC_INTERVAL_MS)
            }
        }
    }

    /** Muodostaa näytteen ja lähettää sen pilveen. */
    private fun flushSample() {
        val deviceKey = prefs.deviceKey ?: return
        val sample = engine?.buildSample() ?: return
        val state = engine?.state?.value ?: return

        val reading = R1Reading(
            sampleId = "${deviceIdentity.hardwareId}-${sample.recordedAt}",
            recordedAt = sample.recordedAt,
            payload = R1PayloadMapper.buildPayload(
                sensors = state.sensors,
                electricalPowerKw = state.electrical?.effectivePowerKw(
                    state.supplyPhase.usesThreeMeters,
                ),
                supplyPhaseUsesThreeMeters = state.supplyPhase.usesThreeMeters,
            ),
            calculated = R1PayloadMapper.buildCalculated(state.cop),
        )

        scope.launch {
            var result = supabase.ingest(deviceKey, listOf(reading))
            if (result.isFailure && refreshDeviceKey()) {
                // Istunto tai laiteavain oli vanhentunut - yritetään uudelleen.
                result = supabase.ingest(prefs.deviceKey ?: deviceKey, listOf(reading))
            }
            result
                .onSuccess {
                    syncStatus.text = "Synkkitty: ${sample.recordedAt}"
                }
                .onFailure { error ->
                    syncStatus.text = "Synkki epäonnistui: ${error.message}"
                }
        }
    }

    // ------------------------------------------------------------ anturit

    /**
     * Päivittää mittausarvot antureiden roolien perusteella.
     *
     * Paineantureille rooli arvataan: 549i on korkeapaine, muut matalapaine.
     * Lämpötilaantureille käyttäjä valitsee roolin.
     */
    private fun applyLiveData() {
        val current = engine ?: return
        val probes = testo.state.value.let { state ->
            (state as? TestoHttpClient.State.Streaming)?.data?.probes ?: emptyList()
        }
        if (probes.isEmpty()) return

        var lowPressure: Double? = null
        var highPressure: Double? = null
        var suction: Double? = null
        var discharge: Double? = null
        var liquid: Double? = null
        var battery: Double? = null

        for (probe in probes) {
            val role = probeRoles[probe.serial] ?: guessRole(probe)
            val temperature = TestoLiveParser.temperatureC(probe)
            val pressure = TestoLiveParser.pressureBarG(probe)
            if (battery == null) battery = TestoLiveParser.batteryPct(probe)

            when (role) {
                ProbeRole.LowPressure -> lowPressure = pressure
                ProbeRole.HighPressure -> highPressure = pressure
                ProbeRole.SuctionTemperature -> suction = temperature
                ProbeRole.DischargeTemperature -> discharge = temperature
                ProbeRole.LiquidTemperature -> liquid = temperature
                null -> Unit
            }
        }

        current.updateSensors(
            SensorSnapshot(
                pLowBarG = lowPressure,
                pHighBarG = highPressure,
                tSuctionC = suction,
                tDischargeC = discharge,
                tLiquidC = liquid,
                batteryPct = battery,
            ),
        )
    }

    /** Arvaa paineanturin roolin anturityypin perusteella. */
    private fun guessRole(probe: TestoLiveParser.ProbeChannel): ProbeRole? {
        if (!probe.isPressureProbe) return null
        return if (probe.deviceId.contains("549")) {
            ProbeRole.HighPressure
        } else {
            ProbeRole.LowPressure
        }
    }

    /** Rakentaa anturilistan ja roolivalitsimet. */
    private fun renderProbes(probes: List<TestoLiveParser.ProbeChannel>) {
        probeContainer.removeAllViews()
        if (probes.isEmpty()) {
            probeHint.visibility = View.VISIBLE
            return
        }
        probeHint.visibility = View.GONE

        for (probe in probes) {
            // Tallennettu rooli ohittaa arvauksen.
            if (!probeRoles.containsKey(probe.serial)) {
                val saved = prefs.roleOf(probe.serial)
                val guessed = saved?.let { ProbeRole.fromName(it) } ?: guessRole(probe)
                if (guessed != null) probeRoles[probe.serial] = guessed
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 8, 0, 8)
            }

            val label = TextView(this).apply {
                text = describeProbe(probe)
                textSize = 13f
                setTextColor(Color.parseColor("#0f172a"))
            }
            row.addView(
                label,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f),
            )

            val spinner = Spinner(this)
            val labels = ProbeRole.entries.map { it.label }
            val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            spinner.adapter = adapter

            val current = probeRoles[probe.serial]
            val index = ProbeRole.entries.indexOfFirst { it == current }
            spinner.setSelection(if (index >= 0) index else 0)
            if (current != null) probeRoles[probe.serial] = current

            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long,
                ) {
                    val role = ProbeRole.entries[position]
                    if (probeRoles[probe.serial] != role) {
                        probeRoles[probe.serial] = role
                        prefs.saveRole(probe.serial, role.name)
                        applyLiveData()
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
            row.addView(
                spinner,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )

            probeContainer.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    /** Muodostaa anturin kuvausrivin. */
    private fun describeProbe(probe: TestoLiveParser.ProbeChannel): String {
        val values = probe.values.entries
            .filter { it.key != "Serial" && it.key != "DeviceId" }
            .map { "${it.key}: ${it.value}" }
            .joinToString(", ")
        return "${probe.deviceId} · ${probe.serial}\n$values"
    }

    // ------------------------------------------------------------ näyttö

    /** Päivittää käyttöliittymän mittausarvot. */
    private fun refreshStatus() {
        val testoState = testo.state.value
        val testoOk = testoState is TestoHttpClient.State.Streaming
        val host = (testoState as? TestoHttpClient.State.Streaming)?.host ?: testo.resolvedHost

        testoStatus.text = buildString {
            append(if (testoOk) "Yhdetty" else "Ei yhteyttä")
            host?.let { append(" · $it") }
            append(" · ${testo.hostSource.label}")
            when (testoState) {
                is TestoHttpClient.State.Streaming -> {
                    append(" · ${testoState.transport.label}")
                    testoState.data.appVersion?.let { append(" · Testo $it") }
                }
                is TestoHttpClient.State.Failed -> append(" · ${testoState.message}")
                else -> Unit
            }
        }

        val powerState = powerMeter.state.value
        powerStatus.text = if (powerState is PowerMeterUdpClient.State.Connected) {
            val reading = powerState.reading
            "Yhdetetty · ${format(reading.effectivePowerKw(SupplyPhase.fromName(prefs.supplyPhaseName).usesThreeMeters), 3)} kW" +
                " · ${format(reading.voltageL1, 0)} V / ${format(reading.currentL1, 1)} A"
        } else {
            "Odottaa mittasalkkua (UDP :47811)"
        }

        if (!measuring && syncStatus.text.isNullOrBlank()) {
            syncStatus.text = "Ei mittausta käynnissä"
        }

        val state = engine?.state?.value
        val cop = state?.cop
        copValue.text = cop?.cop?.let { format(it, 2) } ?: "-"
        copValue.setTextColor(
            when {
                cop?.cop == null -> Color.parseColor("#475569")
                cop.cop < 2.0 -> Color.parseColor("#dc2626")
                cop.cop < 3.0 -> Color.parseColor("#c2410c")
                else -> Color.parseColor("#15803d")
            },
        )
        coolingValue.text = cop?.coolingCapacityKw?.let { format(it, 2) } ?: "-"
        electricalValue.text = cop?.electricalPowerKw?.let { format(it, 3) } ?: "-"
        massFlowValue.text = cop?.massFlowKgS?.let { format(it, 4) } ?: "-"
        superheatValue.text = cop?.let {
            val sh = it.superheatK?.let { v -> format(v, 1) } ?: "-"
            val sc = it.subcoolingK?.let { v -> format(v, 1) } ?: "-"
            "$sh / $sc"
        } ?: "-"

        warnings.text = cop?.warnings?.filter { it.isNotBlank() }
            ?.joinToString("\n") { "• $it" }
            .orEmpty()
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla. */
    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    private companion object {
        /** Synkkitävyys millisekunteina. */
        const val SYNC_INTERVAL_MS = 10_000L
    }
}
