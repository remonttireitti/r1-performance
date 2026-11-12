package fi.remonttireitti.r1.legacy

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
import fi.remonttireitti.r1.data.R1PayloadMapper
import fi.remonttireitti.r1.data.R1Reading
import fi.remonttireitti.r1.data.AlreadyRegisteredException
import fi.remonttireitti.r1.data.SessionManager
import fi.remonttireitti.r1.data.SessionState
import fi.remonttireitti.r1.data.SupabaseClient
import fi.remonttireitti.r1.data.SupabaseErrorKind
import fi.remonttireitti.r1.data.SupabaseException
import fi.remonttireitti.r1.device.DeviceIdentity
import fi.remonttireitti.r1.measurement.AirDuct
import fi.remonttireitti.r1.measurement.AirFlowDirection
import fi.remonttireitti.r1.measurement.AirFlowShape
import fi.remonttireitti.r1.measurement.ChargeAction
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.MeasurementEngine
import fi.remonttireitti.r1.measurement.MeasurementState
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProbeRoles
import fi.remonttireitti.r1.measurement.SensorLinkTracker
import fi.remonttireitti.r1.measurement.SensorMapper
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.SensorStability
import fi.remonttireitti.r1.measurement.SensorStatus
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendGroups
import fi.remonttireitti.r1.measurement.hasData
import fi.remonttireitti.r1.measurement.mergeMissing
import fi.remonttireitti.r1.measurement.partialUploadHint
import fi.remonttireitti.r1.power.PowerMeterUdpClient
import fi.remonttireitti.r1.report.ReportCalculator
import fi.remonttireitti.r1.report.ReportConfig
import fi.remonttireitti.r1.report.ReportKind
import fi.remonttireitti.r1.report.ReportPdf
import fi.remonttireitti.r1.report.ReportPoint
import fi.remonttireitti.r1.report.ReportStore
import fi.remonttireitti.r1.report.ServiceReport
import fi.remonttireitti.r1.report.Verdict
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoConnectionState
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
import java.util.UUID

/**
 * R1 Mittari -legacyversio vanhoille Android-laitteille (Galaxy Tab 3,
 * Android 4.4).
 *
 * Toimintaperiaate on sama kuin modernissa versiossa:
 *  1. Testo Smart -sovelluksen arvot luetaan lähiverkosta (HTTP :54000).
 *  2. ESP32-mittasalkun sähköteho luetaan UDP:llä (:47811).
 *  3. COP lasketaan kylmäpiirin entalpiasta tai ilmanvirtauksesta.
 *  4. Näyte synkronoidaan bc-smartappiin (Supabase).
 *  5. Tyhjennys- ja tiiveyskoe-raportit tallennetaan ja jaetaan PDF:nä.
 *
 * Erot moderniin versioon: ei Composea eikä AndroidX:ää, ja tallennus
 * tehdään SharedPreferencesilla.
 */
class MainActivity : Activity() {

    private lateinit var prefs: LegacyPrefs
    private lateinit var deviceIdentity: DeviceIdentity
    private lateinit var supabase: SupabaseClient
    private lateinit var reportStore: ReportStore

    /**
     * Istunnon hallinta.
     *
     * Uusii vanhentuneen access tokenin ja tallentaa uudet tunnukset.
     */
    private lateinit var sessionManager: SessionManager

    private var engine: MeasurementEngine? = null

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val handler = Handler(Looper.getMainLooper())

    private val testo = TestoHttpClient(this) { host -> prefs.lastTestoHost = host }
    private val powerMeter = PowerMeterUdpClient()

    /** Testo Smart -yhteyden tila (viimeisin data ja katkokset). */
    private val testoConnection = TestoConnectionState()

    /** Viimeisin tiedonsiirtotapa (HTTP tai broadcast). */
    private var testoTransportLabel: String? = null

    private var syncJob: Job? = null
    private var measuring = false

    /** Sydänmentys: pitää laitteen yhteydessä myös ilman mittausta. */
    private var heartbeatJob: Job? = null

    /** Onko ESP32-mittasalkku yhteydessä. */
    private var powerConnected = false

    /** Milloin laite viimeksi ilmoitti olevansa käynnissä (sydänmentys). */
    private var lastHeartbeatAt = 0L

    /** Anturikanavien roolit (avain: `sarja#kanava`). */
    private val probeRoles = mutableMapOf<String, ProbeRole>()

    /** Anturikanavien lukemien ikä ja katkot. */
    private val sensorLinks = SensorLinkTracker()

    /** Ilmanvirtauksen mittauskohtien tiedot (avain: `sarja#kanava`). */
    private val airDucts = mutableMapOf<String, AirDuct>()

    /** Viimeksi piirrettyjen anturikanavien tunniste. */
    private var probeSignature: String = ""

    /** Anturikanavien rivit (avain: `sarja#kanava`). */
    private val probeRows = mutableMapOf<String, ProbeRowViews>()

    /** Auki oleva anturirivi (avain: `sarja#kanava`). */
    private var openProbeKey: String? = null

    /** Estää roolivalitsimen alustavan valinnan tallentumisen. */
    private var bindingRole = false

    /** Testo Smart -osoitekenttä on auki käyttäjän pyynnöstä. */
    private var testoFormOpen = false

    /** Asiakkaat, joille käyttäjä voi kirjoittaa raportteja. */
    private val syncedCustomers = mutableListOf<fi.remonttireitti.r1.data.R1Customer>()

    // ------------------------------------------------------------ raportti

    private var reportKind = ReportKind.Evacuation
    private var reportRecording = false
    private var reportStartedAt = 0L
    private val reportPoints = mutableListOf<ReportPoint>()
    private var reportConfig = ReportConfig()
    private var lastSavedReport: ServiceReport? = null

    // ------------------------------------------------------------ näkymät

    private lateinit var loginGate: LinearLayout
    private lateinit var gateStatus: TextView
    private lateinit var tabBar: LinearLayout
    private lateinit var contentScroll: View
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var loginStatus: TextView
    private lateinit var userEmail: TextView
    private lateinit var userDevice: TextView
    private lateinit var userDeviceStatus: TextView
    private lateinit var testoHostInput: EditText
    private lateinit var testoSourceForm: LinearLayout
    private lateinit var testoSourceToggle: Button
    private lateinit var testoStatus: TextView
    private lateinit var powerStatus: TextView
    private lateinit var syncStatus: TextView
    private lateinit var deviceInfo: TextView
    private lateinit var copValue: TextView
    private lateinit var coolingValue: TextView
    private lateinit var electricalValue: TextView
    private lateinit var airCapacityValue: TextView
    private lateinit var condCapacityValue: TextView
    private lateinit var humidityValue: TextView
    private lateinit var sideCopValue: TextView
    private lateinit var capacityMethod: TextView
    private lateinit var superheatValue: TextView
    private lateinit var refrigerantValue: TextView
    private lateinit var warnings: TextView
    private lateinit var startButton: Button
    private lateinit var saveReadingButton: Button
    private lateinit var headerStatus: TextView
    private lateinit var measurementBadge: TextView
    private lateinit var probeContainer: LinearLayout
    private lateinit var probeHint: TextView
    private lateinit var electricalSourceSpinner: Spinner
    private lateinit var manualPowerInput: EditText
    private lateinit var electricalStatus: TextView
    private lateinit var scaleWeightInput: EditText
    private lateinit var scaleZeroInput: EditText
    private lateinit var chargeAmountInput: EditText
    private lateinit var chargeStatus: TextView
    private lateinit var reportKindSpinner: Spinner
    private lateinit var reportCustomerSpinner: Spinner
    private lateinit var reportThreshold1: EditText
    private lateinit var reportThreshold2: EditText
    private lateinit var reportStatus: TextView
    private lateinit var savedReports: TextView
    private lateinit var trendChartContainer: LinearLayout
    private lateinit var trendSubtitle: TextView
    private lateinit var trendLegend: TextView
    private lateinit var trendSourceCount: TextView
    private lateinit var trendExplanation: TextView

    /** Kylmäpiirin piirikaavio mittausnäkymässä. */
    private lateinit var circuitView: R1CircuitView

    /** Kylmäaineen taulukot: piirikaavio näyttää kyllästyslämpötilat. */
    private var refrigerantProperties: RefrigerantProperties? = null

    /** Ryhmäkaavioiden näkymät: ryhmän tunnus -> kaavio ja selkäteksti. */
    private val trendGroupViews = linkedMapOf<String, TrendChartView>()

    // Näkymät (navigointipalkki).
    private lateinit var connectionSection: LinearLayout
    private lateinit var measurementSection: LinearLayout
    private lateinit var sensorSection: LinearLayout
    private lateinit var chargeSection: LinearLayout
    private lateinit var reportSection: LinearLayout

    /** Aktiivisen välilehdon painike. */
    private val tabButtons = linkedMapOf<Tab, Button>()

    // ------------------------------------------------------------ elinkaari

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LegacyPrefs(this)
        deviceIdentity = DeviceIdentity(this)
        reportStore = ReportStore(this)
        supabase = SupabaseClient(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            deviceIdentity = deviceIdentity,
        )
        sessionManager = SessionManager(
            store = prefs,
            refreshSession = { refreshToken -> supabase.refreshSession(refreshToken) },
            registerDevice = { accessToken, companyId ->
                supabase.ensureDeviceRegistered(accessToken, companyId, deviceIdentity.displayName)
            },
        )

        bindViews()
        restoreState()
        buildEngine()
    }

    private fun bindViews() {
        loginGate = findViewById(R.id.loginGate)
        gateStatus = findViewById(R.id.gateStatus)
        tabBar = findViewById(R.id.tabBar)
        contentScroll = findViewById(R.id.contentScroll)
        emailInput = findViewById(R.id.emailInput)
        passwordInput = findViewById(R.id.passwordInput)
        loginStatus = findViewById(R.id.loginStatus)
        userEmail = findViewById(R.id.userEmail)
        userDevice = findViewById(R.id.userDevice)
        userDeviceStatus = findViewById(R.id.userDeviceStatus)
        testoHostInput = findViewById(R.id.testoHostInput)
        testoSourceForm = findViewById(R.id.testoSourceForm)
        testoSourceToggle = findViewById(R.id.testoSourceToggle)
        testoStatus = findViewById(R.id.testoStatus)
        powerStatus = findViewById(R.id.powerStatus)
        syncStatus = findViewById(R.id.syncStatus)
        deviceInfo = findViewById(R.id.deviceInfo)
        copValue = findViewById(R.id.copValue)
        coolingValue = findViewById(R.id.coolingValue)
        electricalValue = findViewById(R.id.electricalValue)
        airCapacityValue = findViewById(R.id.airCapacityValue)
        condCapacityValue = findViewById(R.id.condCapacityValue)
        humidityValue = findViewById(R.id.humidityValue)
        sideCopValue = findViewById(R.id.sideCopValue)
        capacityMethod = findViewById(R.id.capacityMethod)
        superheatValue = findViewById(R.id.superheatValue)
        refrigerantValue = findViewById(R.id.refrigerantValue)
        warnings = findViewById(R.id.warnings)
        startButton = findViewById(R.id.startButton)
        saveReadingButton = findViewById(R.id.saveReadingButton)
        headerStatus = findViewById(R.id.headerStatus)
        measurementBadge = findViewById(R.id.measurementBadge)
        probeContainer = findViewById(R.id.probeContainer)
        probeHint = findViewById(R.id.probeHint)
        electricalSourceSpinner = findViewById(R.id.electricalSourceSpinner)
        manualPowerInput = findViewById(R.id.manualPowerInput)
        electricalStatus = findViewById(R.id.electricalStatus)
        scaleWeightInput = findViewById(R.id.scaleWeightInput)
        scaleZeroInput = findViewById(R.id.scaleZeroInput)
        chargeAmountInput = findViewById(R.id.chargeAmountInput)
        chargeStatus = findViewById(R.id.chargeStatus)
        reportKindSpinner = findViewById(R.id.reportKindSpinner)
        reportCustomerSpinner = findViewById(R.id.reportCustomerSpinner)
        reportThreshold1 = findViewById(R.id.reportThreshold1)
        reportThreshold2 = findViewById(R.id.reportThreshold2)
        reportStatus = findViewById(R.id.reportStatus)
        savedReports = findViewById(R.id.savedReports)
        trendChartContainer = findViewById(R.id.trendChartContainer)
        trendSubtitle = findViewById(R.id.trendSubtitle)
        trendSubtitle.text = TrendChartCopy.SUBTITLE
        trendLegend = findViewById(R.id.trendLegend)
        trendSourceCount = findViewById(R.id.trendSourceCount)
        trendExplanation = findViewById(R.id.trendExplanation)
        trendExplanation.text = TrendChartCopy.EXPLANATION

        // Kylmäpiirin kaavio: esikatselu mittausnäkymässä ja koko näkymä
        // erillisessä näytössä.
        circuitView = findViewById(R.id.circuitView)
        circuitView.setFill(true)
        findViewById<Button>(R.id.circuitFullButton).setOnClickListener {
            startActivity(Intent(this, R1CircuitActivity::class.java))
        }

        connectionSection = findViewById(R.id.connectionSection)
        measurementSection = findViewById(R.id.measurementSection)
        sensorSection = findViewById(R.id.sensorSection)
        chargeSection = findViewById(R.id.chargeSection)
        reportSection = findViewById(R.id.reportSection)

        // Navigointipalkki: kukin näkymä omana sivuna.
        tabButtons[Tab.MEASUREMENT] = findViewById(R.id.tabMeasurement)
        tabButtons[Tab.SENSORS] = findViewById(R.id.tabSensors)
        tabButtons[Tab.CONNECTIONS] = findViewById(R.id.tabConnections)
        tabButtons[Tab.CHARGE] = findViewById(R.id.tabCharge)
        tabButtons[Tab.REPORTS] = findViewById(R.id.tabReports)
        for ((tab, button) in tabButtons) {
            button.setOnClickListener { showTab(tab) }
        }
        showTab(Tab.MEASUREMENT)

        findViewById<Button>(R.id.loginButton).setOnClickListener { login() }
        findViewById<Button>(R.id.switchUserButton).setOnClickListener { switchUser() }
        findViewById<Button>(R.id.testoConnectButton).setOnClickListener {
            prefs.testoHost = testoHostInput.text.toString().trim()
            testo.setManualHost(prefs.testoHost)
            testoFormOpen = false
            refreshStatus()
        }
        findViewById<Button>(R.id.testoAutoButton).setOnClickListener {
            prefs.testoHost = null
            testoHostInput.setText("")
            testo.setManualHost(null)
            testoFormOpen = false
            refreshStatus()
        }
        // Yhdistettynä osoitekenttä on piilossa; tällä se avataan uudelleen.
        testoSourceToggle.setOnClickListener {
            testoFormOpen = true
            refreshStatus()
        }
        startButton.setOnClickListener {
            if (measuring) stopMeasurement() else startMeasurement()
        }
        saveReadingButton.setOnClickListener { saveReading() }

        // Kaavio: ryhmäkaaviot näkyvät automaattisesti (ei mittarin valintaa).
        updateTrendCharts()

        // Sähkötehon lähde.
        electricalSourceSpinner.adapter = spinnerAdapter(ElectricalSource.entries.map { it.label })
        electricalSourceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val source = ElectricalSource.entries[position]
                engine?.setElectricalSource(source)
                manualPowerInput.visibility =
                    if (source == ElectricalSource.Manual) View.VISIBLE else View.GONE
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        manualPowerInput.addTextChangedListener(onTextChanged { text ->
            engine?.setManualPowerKw(text.toDoubleOrNull())
        })

        // Kylmäaine (vaaka).
        scaleWeightInput.addTextChangedListener(onTextChanged { text ->
            engine?.setScaleWeight(text.toDoubleOrNull())
            refreshChargeStatus()
        })
        scaleZeroInput.addTextChangedListener(onTextChanged { text ->
            engine?.setScaleZero(text.toDoubleOrNull())
            refreshChargeStatus()
        })
        findViewById<Button>(R.id.chargeAddButton).setOnClickListener {
            chargeAmountInput.text.toString().toDoubleOrNull()?.let {
                engine?.addCharge(ChargeAction.Added, it)
                chargeAmountInput.setText("")
                refreshChargeStatus()
            }
        }
        findViewById<Button>(R.id.chargeRecoverButton).setOnClickListener {
            chargeAmountInput.text.toString().toDoubleOrNull()?.let {
                engine?.addCharge(ChargeAction.Recovered, it)
                chargeAmountInput.setText("")
                refreshChargeStatus()
            }
        }

        // Raportit.
        reportCustomerSpinner.adapter = spinnerAdapter(listOf("Ei asiakasta"))
        reportCustomerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val name = syncedCustomers.getOrNull(position - 1)?.name
                reportConfig = reportConfig.copy(customer = name)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        reportKindSpinner.adapter = spinnerAdapter(ReportKind.entries.map { it.label })
        reportKindSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                reportKind = ReportKind.entries[position]
                updateReportFields()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        reportThreshold1.addTextChangedListener(onTextChanged { text ->
            val value = text.toDoubleOrNull() ?: return@onTextChanged
            reportConfig = if (reportKind == ReportKind.Evacuation) {
                reportConfig.copy(targetVacuumMbar = value)
            } else {
                reportConfig.copy(maxDropBarPerHour = value)
            }
        })
        reportThreshold2.addTextChangedListener(onTextChanged { text ->
            val value = text.toIntOrNull() ?: return@onTextChanged
            reportConfig = if (reportKind == ReportKind.Evacuation) {
                reportConfig.copy(holdSeconds = value)
            } else {
                reportConfig.copy(minDurationSeconds = value)
            }
        })
        findViewById<Button>(R.id.reportStartButton).setOnClickListener { startReport() }
        findViewById<Button>(R.id.reportStopButton).setOnClickListener { stopReport() }
        findViewById<Button>(R.id.reportSaveButton).setOnClickListener { saveReport() }
        findViewById<Button>(R.id.reportPdfButton).setOnClickListener { exportLastReportPdf() }
    }

    /** Näkymät navigointipalkissa. */
    private enum class Tab {
        MEASUREMENT,
        SENSORS,
        CONNECTIONS,
        CHARGE,
        REPORTS,
    }

    /**
     * Näyttää vain valitun näkymän osat.
     *
     * Mittausnäkymä pysyy siistinä: yhteydet, anturit, kylmäaine ja
     * raportit ovat omissa näkymissään. Aktiivinen välilehti korostuu
     * sinisellä taustalla.
     */
    private fun showTab(tab: Tab) {
        connectionSection.visibility = if (tab == Tab.CONNECTIONS) View.VISIBLE else View.GONE
        measurementSection.visibility =
            if (tab == Tab.MEASUREMENT) View.VISIBLE else View.GONE
        sensorSection.visibility = if (tab == Tab.SENSORS) View.VISIBLE else View.GONE
        chargeSection.visibility = if (tab == Tab.CHARGE) View.VISIBLE else View.GONE
        reportSection.visibility = if (tab == Tab.REPORTS) View.VISIBLE else View.GONE

        for ((key, button) in tabButtons) {
            val active = key == tab
            button.setBackgroundResource(
                if (active) R.drawable.r1_btn_primary else R.drawable.r1_btn_secondary,
            )
            button.setTextColor(
                color(if (active) R.color.r1_text_on_dark else R.color.r1_primary),
            )
        }
    }

    /** Lukee värin resurssivarannosta. */
    @Suppress("DEPRECATION")
    private fun color(id: Int): Int = resources.getColor(id)

    /**
     * Asettaa tilanäytön "pilleri"-tyylisen taustan.
     *
     * @param view näytettävä tilateksti
     * @param tone tilan väri: vihreä, keltainen, punainen tai harmaa
     */
    private fun pill(view: TextView, tone: Tone) {
        view.setBackgroundResource(
            when (tone) {
                Tone.OK -> R.drawable.r1_status_ok
                Tone.WARN -> R.drawable.r1_status_warn
                Tone.BAD -> R.drawable.r1_status_bad
                Tone.NEUTRAL -> R.drawable.r1_status_neutral
            },
        )
        view.setTextColor(
            color(
                when (tone) {
                    Tone.OK -> R.color.r1_ok
                    Tone.WARN -> R.color.r1_warn
                    Tone.BAD -> R.color.r1_bad
                    Tone.NEUTRAL -> R.color.r1_text_muted
                },
            ),
        )
        val pad = (10 * resources.displayMetrics.density).toInt()
        view.setPadding(pad, pad / 2, pad, pad / 2)
    }

    /** Tilavärit pilleritaustaa varten. */
    private enum class Tone { OK, WARN, BAD, NEUTRAL }

    /**
     * Päivittää trendin ryhmäkaaviot.
     *
     * Kaikki online-mittarit näkyvät automaattisesti ryhminä, joissa on sama
     * yksikkö - sama jaottelu kuin bc-smartappin verkko-UI:ssa. Käsin syötetyt
     * arvot eivät kuulu trendiin.
     */
    private fun updateTrendCharts() {
        val historyPoints = engine?.let { it.history.points() } ?: emptyList()
        val groups = TrendGroups.build(historyPoints)
        val ids = groups.map { it.id }

        // Näkymät rakennetaan vain, kun ryhmien joukko muuttuu.
        if (ids != trendGroupViews.keys.toList() || (groups.isEmpty() && trendChartContainer.childCount > 0)) {
            trendGroupViews.clear()
            trendChartContainer.removeAllViews()
            for (group in groups) {
                val title = TextView(this).apply {
                    text = group.heading()
                    setTextColor(color(R.color.r1_text))
                    textSize = 13f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
                trendChartContainer.addView(title)

                val chart = TrendChartView(this)
                chart.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (200 * resources.displayMetrics.density).toInt(),
                )
                trendChartContainer.addView(chart)
                trendGroupViews[group.id] = chart
            }
            if (groups.isEmpty()) {
                trendChartContainer.addView(TextView(this).apply {
                    text = TrendChartCopy.EMPTY
                    setTextColor(color(R.color.r1_text_muted))
                    textSize = 12f
                })
            }
        }

        for (group in groups) {
            trendGroupViews[group.id]?.setGroup(group)
        }

        val sampleCount = groups.sumOf { group -> group.allPoints().size }
        trendLegend.text = TrendChartCopy.summary(sampleCount, groups.size)
        trendSourceCount.text = TrendChartCopy.sourceCount(historyPoints.size)
    }

    /** Luo yksinkertaisen spinner-adapterin. */
    private fun spinnerAdapter(labels: List<String>): ArrayAdapter<String> {
        val adapter = ArrayAdapter(this, R.layout.r1_spinner_item, labels)
        adapter.setDropDownViewResource(R.layout.r1_spinner_dropdown)
        return adapter
    }

    /** Tekstimuutoksen kuuntelija. */
    private fun onTextChanged(action: (String) -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            action(s?.toString().orEmpty())
        }
    }

    /** Päivittää raportin kentät raportin tyypin mukaan. */
    private fun updateReportFields() {
        if (reportKind == ReportKind.Evacuation) {
            reportThreshold1.hint = "Tavoite mbar abs"
            reportThreshold2.hint = "Pidätysaika s"
            reportThreshold1.setText(reportConfig.targetVacuumMbar.toString())
            reportThreshold2.setText(reportConfig.holdSeconds.toString())
        } else {
            reportThreshold1.hint = "Sallittu pudotus bar/h"
            reportThreshold2.hint = "Vähimmäiskesto s"
            reportThreshold1.setText(reportConfig.maxDropBarPerHour.toString())
            reportThreshold2.setText(reportConfig.minDurationSeconds.toString())
        }
    }

    /** Palauttaa tallennetut tiedot ja asettaa käyttöliittymän tilan. */
    private fun restoreState() {
        emailInput.setText(prefs.email.orEmpty())
        testoHostInput.setText(prefs.testoHost.orEmpty())

        testo.setManualHost(prefs.testoHost)
        testo.setRestoredHost(prefs.lastTestoHost)

        deviceInfo.text = "${deviceIdentity.displayName}\n${deviceIdentity.hardwareId}"

        val loggedIn = hasSession()
        showLoginGate(!loggedIn)
        loginStatus.text = if (loggedIn) {
            "Kirjautuneena: ${prefs.email}"
        } else {
            "Kirjaudu bc-smartappiin"
        }
        pill(loginStatus, if (loggedIn) Tone.OK else Tone.NEUTRAL)

        // Tallennetut kanavakohtaiset roolit.
        for ((key, name) in prefs.channelRoles()) {
            val role = ProbeRole.fromName(name)
            if (role != ProbeRole.None) probeRoles[key] = role
        }

        refreshUserCard()

        if (loggedIn) ensureSession()
    }

    /**
     * Päivittää käyttäjähallinnan kortin.
     *
     * Näyttää kirjautuneen käyttäjän, laitteen tunnukset ja rekisteröinnin
     * tilan.
     */
    private fun refreshUserCard() {
        val loggedIn = hasSession()
        userEmail.text = if (loggedIn) {
            prefs.email ?: "Kirjautunut"
        } else {
            "Ei kirjautunut"
        }
        userDevice.text = "${deviceIdentity.displayName}\n${deviceIdentity.hardwareId}"

        val registered = !prefs.deviceKey.isNullOrBlank()
        userDeviceStatus.text = if (registered) {
            "Laite rekisteröity"
        } else {
            "Ei rekisteröity – kirjaudu sisään"
        }
        pill(userDeviceStatus, if (registered) Tone.OK else Tone.NEUTRAL)
    }

    /**
     * Onko laitteella tallennettu istunto.
     *
     * Access token vanhenee tunnin kuluttua, mutta refresh tokenilla istunto
     * voidaan uudistaa - siksi riittää, että jompikin tunnus on tallessa.
     */
    private fun hasSession(): Boolean =
        !prefs.refreshToken.isNullOrBlank() || !prefs.accessToken.isNullOrBlank()

    /**
     * Varmistaa, että tallennettu istunto on voimassa.
     *
     * Tallennetut tunnukset uudistetaan ensin refresh tokenilla, joten
     * käyttäjän ei tarvitse kirjautua uudelleen. Hylätyt tunnukset johtavat
     * kirjautumisnäkymään selkeällä viestillä. Verkkohäiriö ei kirjaa
     * käyttäjää ulos - vain synkki jää tauolle.
     */
    private fun ensureSession() {
        scope.launch {
            when (val state = sessionManager.restore()) {
                is SessionState.Anonymous -> {
                    prefs.clearAuth()
                    showLoginPanel("Kirjaudu bc-smartappiin", Tone.NEUTRAL)
                }
                is SessionState.Active -> {
                    showLoginGate(false)
                    loginStatus.text = "Kirjautuneena: ${prefs.email}"
                    pill(loginStatus, Tone.OK)
                    refreshUserCard()
                    syncCustomers(state.accessToken)
                    registerDevice(state.accessToken, force = false)
                }
                is SessionState.Rejected -> {
                    // Tunnukset on hylätty: käyttäjän pitää kirjautua uudelleen.
                    prefs.clearAuth()
                    showLoginPanel(state.message)
                }
                is SessionState.Unreachable -> {
                    // Pilvi ei ole tavoitettavissa: kirjautuminen säilyy ja
                    // mittaus jatkuu. Synkki alkaa kun yhteys palaa.
                    showLoginGate(false)
                    loginStatus.text = "Kirjautuneena: ${prefs.email} · " +
                        "bc-smartappiin ei saada yhteyttä – synkki alkaa myöhemmin"
                    pill(loginStatus, Tone.WARN)
                    refreshUserCard()
                }
            }
        }
    }

    /**
     * Näyttää tai piilottaa kirjautumiseulan.
     *
     * Sovellusta käytetään vain kirjautuneena, joten kirjautumattuna
     * välilehdet ja mittausnäkymä piilotetaan kokonaan.
     *
     * @param visible näytetäänkö kirjautumiseula
     */
    private fun showLoginGate(visible: Boolean) {
        loginGate.visibility = if (visible) View.VISIBLE else View.GONE
        tabBar.visibility = if (visible) View.GONE else View.VISIBLE
        contentScroll.visibility = if (visible) View.GONE else View.VISIBLE
    }

    /**
     * Näyttää kirjautumislomakkeen selkeällä viestillä.
     *
     * @param message käyttäjälle näytettävä teksti
     * @param tone viestin väri
     */
    private fun showLoginPanel(message: String, tone: Tone = Tone.BAD) {
        showLoginGate(true)
        gateStatus.text = message
        pill(gateStatus, tone)
        loginStatus.text = message
        pill(loginStatus, tone)
        refreshUserCard()
    }

    /**
     * Vaihdaa käyttäjän.
     *
     * Poistaa vain kirjautumistiedot: laitteen avain, anturien roolit ja
     * Testo-lähde säilyvät.
     */
    private fun switchUser() {
        prefs.clearAuth()
        // Sydänmentys ja live-lähetys loppuvat, jotta laite ei jää
        // lähettämään edellisen käyttäjän lukuja.
        heartbeatJob?.cancel()
        heartbeatJob = null
        stopMeasurement()
        showLoginGate(true)
        gateStatus.text = "Kirjaudu bc-smartappiin"
        pill(gateStatus, Tone.NEUTRAL)
        loginStatus.text = "Kirjaudu bc-smartappiin"
        pill(loginStatus, Tone.NEUTRAL)
        passwordInput.setText("")
        refreshUserCard()
    }

    /**
     * Synkronoi asiakkaat, joille käyttäjä voi kirjoittaa raportteja.
     *
     * Näytössä ovat vain ne asiakkaat, joille käyttäjän oikeudet sallivat
     * raportin kirjoittamisen.
     */
    private fun syncCustomers(accessToken: String) {
        scope.launch {
            supabase.fetchReportableCustomers(accessToken).onSuccess { customers ->
                syncedCustomers.clear()
                syncedCustomers.addAll(customers)
                reportCustomerSpinner.adapter = spinnerAdapter(
                    listOf("Ei asiakasta") + customers.map { it.name },
                )
            }
        }
    }

    /** Luo mittausmoottorin (taulukot ladataan assetsista). */
    private fun buildEngine() {
        scope.launch {
            val tables = withContext(Dispatchers.Default) {
                RefrigerantTableLoader.load(this@MainActivity)
            }
            // Kylmäaineen taulukot ovat myös piirikaavion mittareita varten.
            val properties = RefrigerantProperties(tables)
            refrigerantProperties = properties
            val created = MeasurementEngine(CopCalculator(properties))
            created.setRefrigerant(prefs.refrigerant)
            created.setDeviceType(DeviceType.AirToWater)
            created.setSupplyPhase(SupplyPhase.fromName(prefs.supplyPhaseName))
            engine = created
            startSources()
            updateReportFields()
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
                        // Onnistunut dataluku: yhteys on voimassa.
                        testoConnection.markDataReceived()
                        testoTransportLabel = state.transport.label
                        renderProbes(state.data.probes)
                        applyLiveData()
                    }
                    is TestoHttpClient.State.Failed -> {
                        // Yksittäinen virhe ei katkaise yhteyttä: tila ratkeaa
                        // viimeisimmän datan iän perusteella.
                        testoConnection.markFailure(
                            definitive = TestoConnectionState.isDefinitiveFailure(state.message),
                        )
                    }
                    else -> Unit
                }
                refreshStatus()
            }
        }

        scope.launch {
            powerMeter.state.collect { state ->
                if (state is PowerMeterUdpClient.State.Connected) {
                    powerConnected = true
                    engine?.updateElectrical(state.reading)
                } else {
                    powerConnected = false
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
            gateStatus.text = "Anna sähköposti ja salasana"
            pill(gateStatus, Tone.BAD)
            return
        }

        gateStatus.text = "Kirjaudutaan..."
        pill(gateStatus, Tone.NEUTRAL)
        scope.launch {
            supabase.signIn(email, password)
                .onSuccess { auth ->
                    prefs.accessToken = auth.accessToken
                    prefs.refreshToken = auth.refreshToken
                    prefs.email = email
                    passwordInput.setText("")
                    gateStatus.text = "Kirjautuminen onnistui"
                    pill(gateStatus, Tone.OK)
                    loginStatus.text = "Kirjautuneena: $email"
                    pill(loginStatus, Tone.OK)
                    // Kirjautuminen onnistui, joten mittausasema avautuu.
                    // Laitteen rekisteröinti tehdään jälkikäteen: sen virhe ei
                    // saa lukita käyttäjän ulos, vaan virhe näytetään
                    // käyttäjähallinnan kortissa.
                    showLoginGate(false)
                    // Kirjautuminen rekisteröi laitteen aina: yritys on
                    // valinnainen, mutta ilman rekisteröintiä laitteella ei
                    // ole avainta eikä mittauksia lähetetä.
                    registerDevice(auth.accessToken, force = true)
                }
                .onFailure { error ->
                    val message = error.message ?: "Kirjautuminen epäonnistui"
                    gateStatus.text = message
                    pill(gateStatus, Tone.BAD)
                    loginStatus.text = message
                    pill(loginStatus, Tone.BAD)
                }
        }
    }

    /**
     * Rekisteröi tabletin bc-smartappin `r1_devices`-rekisteriin.
     *
     * Laite rekisteröidään aina: yritys on valinnainen, laite voi olla
     * käyttäjäkohtainen.
     *
     * @param accessToken käyttäjän access token
     * @param force rekisteröidään vaikka laite olisi jo rekisteröity
     */
    private fun registerDevice(accessToken: String, force: Boolean = false) {
        scope.launch {
            val profile = supabase.fetchProfile(accessToken).getOrNull()
            // Yritys on valinnainen: laite voi olla käyttäjäkohtainen.
            val companyId = profile?.companyId

            val result = sessionManager.ensureDeviceRegistered(
                accessToken = accessToken,
                companyId = companyId,
                user = prefs.email,
                force = force,
            )
            when {
                result.isSuccess -> {
                    // Avain ja tunnus tallennetaan SessionManagerin kautta.
                    showLoginGate(false)
                    loginStatus.text = "Kirjautuneena: ${prefs.email}"
                    pill(loginStatus, Tone.OK)
                }
                // Laite on jo rekisteröity tälle käyttäjälle: mitään ei tehdä.
                result.exceptionOrNull() is AlreadyRegisteredException -> {
                    showLoginGate(false)
                    loginStatus.text = "Kirjautuneena: ${prefs.email}"
                    pill(loginStatus, Tone.OK)
                }
                else -> {
                    // Kirjautuminen onnistui, joten mittausasema pysyy
                    // auki. Rekisteröintivirhe näytetään käyttäjähallinnassa.
                    val message = result.exceptionOrNull()?.message
                        ?: "Laitteen rekisteröinti epäonnistui"
                    loginStatus.text = message
                    pill(loginStatus, Tone.BAD)
                }
            }
            syncCustomers(accessToken)
            refreshUserCard()
            refreshStatus()
            // Laite alkaa lähettää live-arvoja ja pitää yhteyttä yllä.
            startHeartbeatLoop()
            autoStartLiveTracking()
        }
    }

    /**
     * Käynnistää live-seurannan, jos laite on rekisteröity.
     *
     * Trendit verkkosivulla tulevat suoraan laitteesta, joten lähetys ei
     * riippu siitä, onko käyttäjä ehtinyt painaa "Aloita mittaus".
     */
    private fun autoStartLiveTracking() {
        if (!hasSession()) return
        if (prefs.deviceKey.isNullOrBlank()) return
        if (measuring) return
        startMeasurement()
    }

    // ------------------------------------------------------------ mittaus

    private fun startMeasurement() {
        // Mittausasemaa käytetään vain kirjautuneena. Ilman istuntoa
        // mittaus ei käynnisty, jotta laite ei lähetä lukuja vieraalle.
        if (!hasSession()) {
            showLoginPanel("Kirjaudu bc-smartappiin ennen mittauksen aloittamista.", Tone.NEUTRAL)
            return
        }
        // Mittaus käynnistyy myös ilman Testo-yhteyttä: käyttäjälle näytetään
        // "ei anturidataa" -varoitus, eikä mittaus kaadu.
        measuring = true
        engine?.setRunning(true)
        startButton.text = "Pysäytä mittaus"
        startButton.setBackgroundResource(R.drawable.r1_btn_danger)
        startSyncLoop()
        flushSample()
        refreshStatus()
    }

    private fun stopMeasurement() {
        measuring = false
        engine?.setRunning(false)
        startButton.text = "Aloita mittaus"
        startButton.setBackgroundResource(R.drawable.r1_btn_primary)
        syncJob?.cancel()
        syncJob = null
        flushSample()
        refreshStatus()
    }

    /** Tallentaa hetkellisen lukeman bc-smartappiin ilman jatkuvaa synkkiä. */
    private fun saveReading() {
        if (prefs.deviceKey.isNullOrBlank()) {
            toast("Kirjaudu ensin bc-smartappiin")
            return
        }
        flushSample()
        toast("Lukema lähetetty bc-smartappiin")
    }

    /** Näyttää lyhyen ilmoituksen käyttäjälle. */
    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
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
        // Kirjautumattoman laitteen dataa ei lähetetä, ja syy näytetään.
        if (!hasSession()) {
            syncStatus.text = "Kirjaudu bc-smartappiin, jotta mittaukset lähtevät."
            pill(syncStatus, Tone.BAD)
            return
        }

        // Ilman laitteen avainta näytettä ei voi lähettää. Syy näytetään
        // käyttäjälle, jotta ongelma ei jää arvailuun.
        val deviceKey = prefs.deviceKey
        if (deviceKey.isNullOrBlank()) {
            syncStatus.text = "Laite ei ole rekisteröity bc-smartappiin - kirjaudu uudelleen (Yhteydet)"
            pill(syncStatus, Tone.BAD)
            return
        }
        val sample = engine?.buildSample() ?: return
        val state = engine?.state?.value ?: return
        val uploadHint = state.sensors.partialUploadHint()

        val reading = R1Reading(
            sampleId = "${deviceIdentity.hardwareId}-${sample.recordedAt}",
            recordedAt = sample.recordedAt,
            payload = R1PayloadMapper.buildPayload(
                sensors = state.sensors,
                electricalPowerKw = engine?.measuredPowerKw(state),
                supplyPhaseUsesThreeMeters = state.supplyPhase.usesThreeMeters,
                electricalPhaseEstimate = engine?.electricalPhaseEstimate(state) == true,
                charge = state.scale,
                evapCapacityKw = state.evapCapacityKw,
                condCapacityKw = state.condCapacityKw,
                statusFields = SensorStatus.buildStatusFields(
                    channelRoles = probeRoles,
                    sensors = state.sensors,
                    electricalConnected = powerConnected,
                    electricalEnabled = powerConnected ||
                        state.electricalSource == ElectricalSource.Esp32,
                ),
            ),
            calculated = R1PayloadMapper.buildCalculated(state.cop),
        )

        scope.launch {
            // Palvelin vaatii käyttäjän tunnuksen: pelkkä laiteavain ei riitä.
            var token = prefs.accessToken
            if (token.isNullOrBlank()) token = sessionManager.refreshAccessToken()
            if (token.isNullOrBlank()) {
                syncStatus.text = "Kirjaudu uudelleen sisään"
                pill(syncStatus, Tone.BAD)
                return@launch
            }
            // Anturiroolit mukana: pilvi näyttää saman roolin verkko-UI:ssa heti,
            // kun rooli vaihtuu tässä sovelluksessa.
            val roleReports = ProbeRoles.reports(currentProbes(), probeRoles)
            var result = supabase.ingest(token, deviceKey, listOf(reading), roleReports)
            if (result.isFailure && recoverFromSendFailure(result.exceptionOrNull())) {
                // Istunto tai laiteavain oli vanhentunut - yritetään uudelleen.
                result = supabase.ingest(
                    prefs.accessToken ?: token,
                    prefs.deviceKey ?: deviceKey,
                    listOf(reading),
                    roleReports,
                )
            }
            result
                .onSuccess {
                    syncStatus.text = uploadHint ?: "Synkkitty: ${sample.recordedAt}"
                    pill(syncStatus, if (uploadHint != null) Tone.WARN else Tone.OK)
                }
                .onFailure { error ->
                    syncStatus.text = "Synkki epäonnistui: ${error.message}"
                    pill(syncStatus, Tone.BAD)
                }
        }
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
        // saadaan uusi avain. Avain kiertyy vain virhetilanteessa. Istunnon
        // vanheneminen ei ole laitteen virhe, joten silloin avainta ei kierretä.
        if (isDeviceKeyRejected(error)) {
            val profile = supabase.fetchProfile(accessToken).getOrNull()
            val registration = sessionManager.ensureDeviceRegistered(
                accessToken = accessToken,
                companyId = profile?.companyId,
                user = prefs.email,
                force = true,
            )
            if (registration.isFailure) return false
            refreshUserCard()
        }
        return true
    }

    /**
     * Onko palvelin hylännyt laitteen avaimen.
     *
     * Istunnon vanheneminen (401) ei ole laitteen virhe: silloin uudistetaan
     * vain käyttäjän tunnukset eikä laitteen avainta kierretä.
     */
    private fun isDeviceKeyRejected(error: Throwable?): Boolean {
        val exception = error as? SupabaseException ?: return false
        if (exception.kind == SupabaseErrorKind.Session) return false
        return exception.code == 401 && exception.kind == SupabaseErrorKind.DeviceKey
    }

    // ---------------------------------------------------------- sydänmentys

    /**
     * Lähettää sydämentyksen 45 sekunnin välein.
     *
     * Sydäntyksessä laite vain ilmoittaa olevansa käynnissä: mittauksia ei
     * tallenneta. Näin laitteen "viimeisin yhteys" pysyy tuoreena ja
     * verkko-UI näyttää laitteen yhdistettynä myös ilman mittausta.
     */
    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                sendHeartbeat()
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    /**
     * Lähettää yhden sydämentyksen.
     *
     * @return true, jos yhteys onnistui
     */
    private suspend fun sendHeartbeat(): Boolean {
        if (!hasSession()) return false
        val deviceKey = prefs.deviceKey
        if (deviceKey.isNullOrBlank()) return false

        val roleReports = ProbeRoles.reports(currentProbes(), probeRoles)
        // Palvelin vaatii käyttäjän tunnuksen myös sydäntykseen.
        val token = prefs.accessToken ?: sessionManager.refreshAccessToken()
        if (token.isNullOrBlank()) return false
        var result = supabase.sendHeartbeat(token, deviceKey, roleReports)
        if (result.isFailure && recoverFromSendFailure(result.exceptionOrNull())) {
            result = supabase.sendHeartbeat(
                prefs.accessToken ?: token,
                prefs.deviceKey ?: deviceKey,
                roleReports,
            )
        }
        return result.isSuccess.also { ok ->
            if (ok) {
                lastHeartbeatAt = System.currentTimeMillis()
            }
        }
    }

    // ------------------------------------------------------------ anturit

    /**
     * Nykyiset Testo Smart -anturit.
     */
    private fun currentProbes(): List<TestoLiveParser.ProbeChannel> =
        testo.state.value.let { state ->
            (state as? TestoHttpClient.State.Streaming)?.data?.probes ?: emptyList()
        }

    /**
     * Päivittää mittausarvot anturikanavien roolien perusteella.
     */
    private fun applyLiveData() {
        val current = engine ?: return
        val probes = currentProbes()
        if (probes.isEmpty()) return

        val snapshot = SensorMapper.map(
            probes = probes,
            roles = probeRoles,
            ducts = airDucts,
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
        current.updateSensors(snapshot)
        recordReportPoint(snapshot, probes)
    }

    /**
     * Rakentaa anturilistan ja roolivalitsimet.
     *
     * Jokainen Testo Smart -kanava on oma mittauksensa, joten roolit
     * annetaan kanavakohtaisesti. Roolivalikko rajataan kanavan tyypin
     * mukaan: paineanturiin ei voi valita lämpötilaroolia.
     *
     * Rivit ovat kompakteja: roolivalitsin ja ilmanvirtauksen mittauskohta
     * näkyvät vain avatussa rivissä, ja vain yksi rivi kerrallaan on auki.
     * Arvot päivittyvät ilman että listaa rakennetaan uudelleen.
     */
    private fun renderProbes(probes: List<TestoLiveParser.ProbeChannel>) {
        val signature = probes.joinToString("|") { probe ->
            probe.serial + ":" + probe.channels.joinToString(",") { it.name }
        }
        if (signature != probeSignature) {
            probeSignature = signature
            buildProbeRows(probes)
        }
        updateProbeValues(probes)
    }

    /** Rakentaa anturirivit ja niiden asetukset. */
    private fun buildProbeRows(probes: List<TestoLiveParser.ProbeChannel>) {
        probeContainer.removeAllViews()
        probeRows.clear()
        openProbeKey = null

        if (probes.isEmpty()) {
            probeHint.visibility = View.VISIBLE
            return
        }
        probeHint.visibility = View.GONE

        for (probe in probes) {
            for (channel in probe.channels) {
                val key = TestoChannelKeys.key(probe.serial, channel.name)

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundResource(R.drawable.r1_probe_row)
                    setPadding(12, 8, 8, 8)
                }

                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setOnClickListener { toggleProbeRow(key) }
                }
                val title = TextView(this).apply {
                    text = "${probe.deviceId} · ${channel.name}"
                    textSize = 13f
                    setTextColor(color(R.color.r1_text))
                }
                val value = TextView(this).apply {
                    text = channel.format(2)
                    textSize = 15f
                    setTextColor(color(R.color.r1_primary))
                }
                val roleText = TextView(this).apply {
                    textSize = 11f
                    setTextColor(color(R.color.r1_text_muted))
                }
                val qualityText = TextView(this).apply {
                    textSize = 11f
                    setTextColor(color(R.color.r1_text_muted))
                }
                texts.addView(title)
                texts.addView(value)
                texts.addView(roleText)
                texts.addView(qualityText)
                row.addView(
                    texts,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                )

                val chevron = TextView(this).apply {
                    text = "▼"
                    textSize = 14f
                    setTextColor(color(R.color.r1_text_muted))
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setOnClickListener { toggleProbeRow(key) }
                }
                row.addView(
                    chevron,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )

                // Rooli ja mittauskohta näkyvät vain avatussa rivissä.
                val details = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.r1_probe_row)
                    setPadding(12, 6, 8, 8)
                    visibility = View.GONE
                }

                val spinner = Spinner(this).apply {
                    setBackgroundResource(R.drawable.r1_input)
                }
                val options = ProbeRole.entries.filter {
                    it == ProbeRole.None || it.kind == channel.kind
                }
                spinner.adapter = spinnerAdapter(options.map { it.label })

                val current = probeRoles[key]
                val index = options.indexOfFirst { it == current }
                bindingRole = true
                spinner.setSelection(if (index >= 0) index else 0)
                bindingRole = false

                spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        parent: AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long,
                    ) {
                        if (bindingRole) return
                        val role = options[position]
                        // Ohitetaan valinnat, jotka eivät muuta roolia
                        // (spinneri ilmoittaa myös alustavan valinnan).
                        val current = probeRoles[key]
                        if (current == role) return
                        if (current == null && role == ProbeRole.None) return
                        probeRoles[key] = role
                        prefs.saveChannelRole(key, role.name)
                        roleText.text = roleLabel(role)
                        applyLiveData()
                    }

                    override fun onNothingSelected(parent: AdapterView<*>?) = Unit
                }
                details.addView(
                    spinner,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )

                probeContainer.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
                probeContainer.addView(
                    details,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )

                // Ilmanvirtauksen mittauskohta: suunta, muoto ja aukon mitat.
                if (channel.kind == ChannelKind.Velocity) {
                    details.addView(buildDuctRow(key))
                }

                probeRows[key] = ProbeRowViews(value, roleText, qualityText, chevron, details)
                roleText.text = roleLabel(current)
                bindQuality(qualityText, key)
            }
        }
    }

    /** Päivittää rivien live-arvot ja roolit ilman listan uudelleenrakennusta. */
    private fun updateProbeValues(probes: List<TestoLiveParser.ProbeChannel>) {
        for (probe in probes) {
            for (channel in probe.channels) {
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                val views = probeRows[key] ?: continue
                views.value.text = channel.format(2)
                views.role.text = roleLabel(probeRoles[key])
                bindQuality(views.quality, key)
            }
        }
    }

    /** Avaa tai sulkee rivin; vain yksi rivi kerrallaan on auki. */
    private fun toggleProbeRow(key: String) {
        openProbeKey = if (openProbeKey == key) null else key
        probeRows.forEach { (rowKey, views) ->
            val open = rowKey == openProbeKey
            views.details.visibility = if (open) View.VISIBLE else View.GONE
            views.chevron.text = if (open) "▲" else "▼"
        }
    }

    /** Roolin teksti rivin näkymässä. */
    private fun roleLabel(role: ProbeRole?): String = when {
        role == null || role == ProbeRole.None -> "Rooli: ei valittu"
        else -> "Rooli: ${role.label}"
    }

    /** Yksi anturikanavan rivi ja sen avattavat asetukset. */
    private class ProbeRowViews(
        val value: TextView,
        val role: TextView,
        val quality: TextView,
        val chevron: TextView,
        val details: LinearLayout,
    )

    /** Päivittää kanavan yhteyden laadun tekstin. */
    private fun bindQuality(view: TextView, key: String) {
        val quality = sensorLinks.status(key)
        view.text = quality.text
        view.setTextColor(
            color(
                when (quality.stability) {
                    SensorStability.Good -> R.color.r1_ok
                    SensorStability.Unstable -> R.color.r1_warn
                    SensorStability.Lost -> R.color.r1_bad
                },
            ),
        )
    }

    /** Ilmanvirtauksen mittauskohtan rivi (suunta, muoto, mitat). */
    private fun buildDuctRow(key: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.r1_probe_row)
            setPadding(12, 6, 8, 8)
        }

        val directionSpinner = Spinner(this).apply {
            setBackgroundResource(R.drawable.r1_input)
        }
        directionSpinner.adapter = spinnerAdapter(AirFlowDirection.entries.map { it.label })
        val shapeSpinner = Spinner(this).apply {
            setBackgroundResource(R.drawable.r1_input)
        }
        shapeSpinner.adapter = spinnerAdapter(AirFlowShape.entries.map { it.label })
        val diameterInput = EditText(this).apply {
            hint = "Halkaisija mm"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 12f
            setBackgroundResource(R.drawable.r1_input)
        }
        val widthInput = EditText(this).apply {
            hint = "Leveys mm"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 12f
            setBackgroundResource(R.drawable.r1_input)
        }
        val heightInput = EditText(this).apply {
            hint = "Korkeus mm"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            textSize = 12f
            setBackgroundResource(R.drawable.r1_input)
        }

        val duct = airDucts[key] ?: AirDuct()
        directionSpinner.setSelection(AirFlowDirection.entries.indexOf(duct.direction))
        shapeSpinner.setSelection(AirFlowShape.entries.indexOf(duct.shape))
        diameterInput.setText(duct.diameterMm?.toString().orEmpty())
        widthInput.setText(duct.widthMm?.toString().orEmpty())
        heightInput.setText(duct.heightMm?.toString().orEmpty())

        fun update() {
            val shape = AirFlowShape.entries[shapeSpinner.selectedItemPosition]
            airDucts[key] = AirDuct(
                direction = AirFlowDirection.entries[directionSpinner.selectedItemPosition],
                shape = shape,
                diameterMm = if (shape == AirFlowShape.Round) {
                    diameterInput.text.toString().toDoubleOrNull()
                } else {
                    null
                },
                widthMm = if (shape == AirFlowShape.Square) {
                    widthInput.text.toString().toDoubleOrNull()
                } else {
                    null
                },
                heightMm = if (shape == AirFlowShape.Square) {
                    heightInput.text.toString().toDoubleOrNull()
                } else {
                    null
                },
            )
            applyLiveData()
        }

        directionSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                update()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        shapeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                update()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        diameterInput.addTextChangedListener(onTextChanged { update() })
        widthInput.addTextChangedListener(onTextChanged { update() })
        heightInput.addTextChangedListener(onTextChanged { update() })

        row.addView(
            directionSpinner,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            shapeSpinner,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            diameterInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            widthInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.addView(
            heightInput,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        return row
    }

    // ------------------------------------------------------------ raportit

    /** Aloittaa raporttimittauksen. */
    private fun startReport() {
        reportRecording = true
        reportStartedAt = System.currentTimeMillis()
        reportPoints.clear()
        refreshReportStatus()
    }

    /** Lopettaa raporttimittauksen ja arvioi tuloksen. */
    private fun stopReport() {
        if (!reportRecording) return
        reportRecording = false
        refreshReportStatus()
    }

    /** Tallentaa raportin laitteelle. */
    private fun saveReport() {
        if (reportPoints.size < 2) return
        val result = ReportCalculator.evaluate(reportKind, reportPoints.toList(), reportConfig)
        val report = ServiceReport(
            id = UUID.randomUUID().toString(),
            kind = reportKind,
            title = "${reportKind.label}raportti",
            customer = reportConfig.customer,
            device = reportConfig.device,
            startedAtMillis = reportStartedAt,
            durationMillis = (reportPoints.last().tMillis - reportPoints.first().tMillis)
                .coerceAtLeast(0L),
            config = reportConfig,
            points = reportPoints.toList(),
            result = result,
        )
        reportStore.save(report)
        lastSavedReport = report
        refreshSavedReports()
        refreshReportStatus()
    }

    /** Kirjoittaa viimeisimmän raportin PDF-muotoon ja jakaa sen. */
    private fun exportLastReportPdf() {
        val report = lastSavedReport ?: return
        val file = ReportPdf.write(this, report, deviceIdentity.hardwareId)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file))
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, "Jaa raportti")) }
            .onFailure { reportStatus.text = "PDF tallennettu: ${file.absolutePath}" }
    }

    /** Lisää mittauspisteen käynnissä olevaan raporttiin. */
    private fun recordReportPoint(
        snapshot: SensorSnapshot,
        probes: List<TestoLiveParser.ProbeChannel>,
    ) {
        if (!reportRecording) return
        val now = System.currentTimeMillis()
        val last = reportPoints.lastOrNull()
        if (last != null && now - last.tMillis < 1000L) return

        val pressureG = snapshot.vacuumBarG ?: snapshot.pLowBarG ?: snapshot.pHighBarG ?: return
        val temperature = probes.asSequence()
            .flatMap { it.channels.asSequence() }
            .firstOrNull { it.kind == ChannelKind.Temperature }
            ?.value

        reportPoints += ReportPoint(
            tMillis = now,
            pressureBarG = pressureG,
            pressureBarAbs = pressureG + reportConfig.atmosphereBar,
            temperatureC = temperature,
        )
    }

    /** Päivittää raportin tilan näytölle. */
    private fun refreshReportStatus() {
        val result = ReportCalculator.evaluate(reportKind, reportPoints.toList(), reportConfig)
        val durationSec = if (reportPoints.size >= 2) {
            (reportPoints.last().tMillis - reportPoints.first().tMillis) / 1000
        } else {
            0
        }
        val lastPressure = reportPoints.lastOrNull()
        reportStatus.text = buildString {
            append(if (reportRecording) "MITTAUS käynnissä" else "Ei mittausta")
            append(" · ${reportPoints.size} pistettä")
            append(" · ${durationSec} s")
            lastPressure?.let {
                val abs = it.pressureBarAbs ?: (it.pressureBarG ?: 0.0) + reportConfig.atmosphereBar
                append("\nPaine: ${format(abs * 1000.0, 1)} mbar (abs)")
            }
            if (reportPoints.size >= 2) {
                append("\n${result.verdict.label}: ${result.summary}")
                result.metrics.forEach { metric ->
                    append("\n${metric.label}: ${format(metric.value, 2)} ${metric.unit}")
                }
                result.notes.forEach { append("\n• $it") }
            }
        }
        pill(
            reportStatus,
            when {
                reportRecording -> Tone.OK
                reportPoints.size < 2 -> Tone.NEUTRAL
                result.verdict == Verdict.Pass -> Tone.OK
                result.verdict == Verdict.Fail -> Tone.BAD
                else -> Tone.WARN
            },
        )
    }

    /** Päivittää tallennettujen raporttien listan. */
    private fun refreshSavedReports() {
        val reports = reportStore.list()
        savedReports.text = if (reports.isEmpty()) {
            "Ei tallennettuja raportteja"
        } else {
            buildString {
                append("Tallennetut raportit:")
                reports.take(6).forEach { report ->
                    append("\n• ${report.kind.label} · ${report.result.verdict.label}")
                    append(" · ${report.points.size} pkt")
                }
            }
        }
    }

    // ------------------------------------------------------------ näyttö

    /** Päivittää käyttöliittymän mittausarvot. */
    private fun refreshStatus() {
        sensorLinks.expireStale()
        probeRows.forEach { (key, views) -> bindQuality(views.quality, key) }

        val testoState = testo.state.value
        val status = testoConnection.status()
        val testoOk = status.connected
        val host = (testoState as? TestoHttpClient.State.Streaming)?.host ?: testo.resolvedHost

        testoStatus.text = buildString {
            append(status.text)
            host?.let { append(" · $it") }
            append(" · ${testo.hostSource.label}")
            when (testoState) {
                is TestoHttpClient.State.Streaming -> {
                    append(" · ${testoState.transport.label}")
                    testoState.data.appVersion?.let { append(" · Testo $it") }
                }
                is TestoHttpClient.State.Failed -> {
                    append(" · ${testoState.message}")
                    // Viimeisin tiedonsiirtotapa säilytetään näkyvissä.
                    testoTransportLabel?.let { append(" · $it") }
                }
                else -> testoTransportLabel?.let { append(" · $it") }
            }
        }
        pill(
            testoStatus,
            when {
                testoOk -> Tone.OK
                // Viimeisin data on vielä näkyvissä: yhteys on katkennut, mutta
                // käyttäjä näkee arvot.
                status.secondsSinceData != null -> Tone.WARN
                testoState is TestoHttpClient.State.Failed -> Tone.BAD
                else -> Tone.NEUTRAL
            },
        )

        // Yhdistettynä näytetään vain tila ja "Vaihda lähde" -nappi.
        val showSourceForm = !testoOk || testoFormOpen
        testoSourceForm.visibility = if (showSourceForm) View.VISIBLE else View.GONE
        testoSourceToggle.visibility =
            if (testoOk && !testoFormOpen) View.VISIBLE else View.GONE

        val powerState = powerMeter.state.value
        powerStatus.text = if (powerState is PowerMeterUdpClient.State.Connected) {
            val reading = powerState.reading
            "Yhdetetty · ${format(reading.effectivePowerKw(SupplyPhase.fromName(prefs.supplyPhaseName).usesThreeMeters), 3)} kW" +
                " · ${format(reading.voltageL1, 0)} V / ${format(reading.currentL1, 1)} A"
        } else {
            "Odottaa mittasalkkua (UDP :47811)"
        }
        pill(
            powerStatus,
            if (powerState is PowerMeterUdpClient.State.Connected) Tone.OK else Tone.NEUTRAL,
        )

        if (!measuring && syncStatus.text.isNullOrBlank()) {
            syncStatus.text = if (lastHeartbeatAt > 0L) {
                "Yhteys bc-smartappiin: ${formatClock(lastHeartbeatAt)}"
            } else {
                "Ei mittausta käynnissä"
            }
        }
        val syncText = syncStatus.text?.toString().orEmpty()
        pill(
            syncStatus,
            when {
                syncText.startsWith("Synkki epäonnistui") ||
                    syncText.startsWith("Kirjaudu") ||
                    syncText.contains("ei ole rekisteröity") ||
                    syncText.contains("vanhentunut") -> Tone.BAD
                syncText.startsWith("Mittaus lähtee") ||
                    syncText.startsWith("Anturidataa ei ole") -> Tone.WARN
                syncText.startsWith("Synkkitty") -> Tone.OK
                else -> Tone.NEUTRAL
            },
        )

        val engineState = engine?.state?.value
        val cop = engineState?.cop
        // COP: kylmäaineen tilasta laskettu arvo tai lämpötehosta laskettu
        // arvo. Näin COP syntyy myös silloin, kun korkeapainetta ei mitata
        // ja sähköteho on syötetty käsin.
        val effectiveCop = cop?.cop ?: engineState?.sideCop
        copValue.text = effectiveCop?.let { format(it, 2) } ?: "-"
        copValue.setTextColor(
            when {
                effectiveCop == null -> color(R.color.r1_text_subtle)
                effectiveCop < 2.0 -> color(R.color.r1_bad)
                effectiveCop < 3.0 -> color(R.color.r1_warn)
                else -> color(R.color.r1_ok)
            },
        )
        coolingValue.text = cop?.coolingCapacityKw?.let { format(it, 2) } ?: "-"
        electricalValue.text = (cop?.electricalPowerKw ?: engineState?.let { engine?.effectivePowerKw(it) })
            ?.let { format(it, 3) } ?: "-"
        airCapacityValue.text = engineState?.evapCapacityKw?.let { format(it, 2) } ?: "-"
        condCapacityValue.text = engineState?.condCapacityKw?.let { format(it, 2) } ?: "-"
        sideCopValue.text = engineState?.sideCop?.let { format(it, 2) } ?: "-"
        humidityValue.text = engineState?.let { state ->
            val humidity = state.sensors.evapAirInHumidityPct
                ?: state.sensors.humidityPct
                ?: state.sensors.condAirInHumidityPct
            humidity?.let { format(it, 0) }
        } ?: "-"

        // Näytetään käyttäjälle, miten ilmapuolen tehot laskettiin.
        capacityMethod.text = listOfNotNull(
            engineState?.evapCapacityMethod?.let { "Höyrystin: $it" },
            engineState?.condCapacityMethod?.let { "Lauhdutin: $it" },
        ).joinToString(" · ")
        superheatValue.text = cop?.let {
            val sh = it.superheatK?.let { v -> format(v, 1) } ?: "-"
            val sc = it.subcoolingK?.let { v -> format(v, 1) } ?: "-"
            "$sh / $sc"
        } ?: "-"
        refrigerantValue.text = engineState?.scale?.netKg?.let { format(it, 2) } ?: "-"

        val warningLines = mutableListOf<String>()
        if (measuring && engineState?.let { it.sensors.hasData } != true) {
            // Mittaus käynnistyy myös ilman anturidataa - käyttäjälle
            // kerrotaan, ettei arvot päivity.
            warningLines += "• Ei anturidataa - Testo Smart -yhteyttä ei ole. " +
                "Mittaus käynnissä, mutta arvot eivät päivity."
        }
        cop?.warnings?.filter { it.isNotBlank() }?.forEach { warningLines += "• $it" }
        val warningText = warningLines.joinToString("\n")
        warnings.text = warningText
        if (warningText.isEmpty()) {
            warnings.visibility = View.GONE
        } else {
            warnings.visibility = View.VISIBLE
            pill(warnings, Tone.WARN)
        }

        electricalStatus.text = buildString {
            append("Lähde: ${engineState?.electricalSource?.label ?: "-"}")
            append(" · Sähköteho: ${format(engineState?.electrical?.effectivePowerKw(false) ?: 0.0, 3)} kW")
            engineState?.evapCapacityKw?.let { append(" · Ilmapuolen teho: ${format(it, 2)} kW") }
            engineState?.condCapacityKw?.let { append(" · Lauhdutin: ${format(it, 2)} kW") }
            engineState?.sideCop?.let { append(" · Ilmapuolen COP: ${format(it, 2)}") }
        }

        // Otsikkorivi: yhteyden ja mittauksen tila yhdellä silmäyksellä.
        val connected = testoOk
        headerStatus.text = when {
            measuring && connected -> "MITTAUS"
            measuring -> "MITTAUS · ei yhteyttä"
            connected -> "YHTEYS"
            else -> "EI YHTEYTTÄ"
        }
        headerStatus.setBackgroundResource(R.drawable.r1_badge_dark)
        headerStatus.setTextColor(
            color(
                when {
                    measuring && connected -> R.color.r1_ok_bg
                    connected -> R.color.r1_text_on_dark
                    else -> R.color.r1_warn_bg
                },
            ),
        )

        // Mittauskortin tila.
        measurementBadge.text = if (measuring) "Mittaus käynnissä" else "Ei mittausta"
        pill(measurementBadge, if (measuring) Tone.OK else Tone.NEUTRAL)

        // Kaavio: uusi piste kerran sekunnin välein, piirros päivittyy heti.
        engine?.recordHistoryPoint()
        updateTrendCharts()
        refreshCircuit(engineState)

        refreshChargeStatus()
        if (reportRecording || reportPoints.isNotEmpty()) refreshReportStatus()
    }

    /**
     * Päivittää kylmäpiirin piirikaavion.
     *
     * Kaavio näyttää samat arvot kuin PC-sovellus ja verkkokäyttöliittymä:
     * painemittarit, lämpötilatunnisteet, sähkölaatikko ja lämmityspiiri.
     * Puuttuvat arvot näkyvät tekstinä "ei mitattu".
     *
     * @param state mittausmoottorin tila (null = ei piirros päivitystä)
     */
    private fun refreshCircuit(state: MeasurementState?) {
        if (state == null) return

        // Antureiden arvot täydentävät käsinsyötetyt ja projektin arvot.
        val sensors = state.sensors
            .mergeMissing(state.manualSensors)
            .mergeMissing(state.projectSensors)
        val fluid = state.refrigerant.ifBlank { prefs.refrigerant }
        val properties = refrigerantProperties
        val threePhase = state.supplyPhase.usesThreeMeters
        val evapAir = state.deviceType != DeviceType.WaterToWater
        val powerKw = engine?.effectivePowerKw(state)
            ?: state.cop?.electricalPowerKw
            ?: state.manualPowerKw
            ?: state.electrical?.effectivePowerKw(threePhase)

        val model = R1CircuitModel(
            fluid = fluid,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
            tExpansionOutC = sensors.tExpansionOutC,
            electricalPowerKw = powerKw,
            electricalCurrentA = sensors.electricalCurrentA ?: state.electrical?.currentL1,
            threePhase = threePhase,
            electricalConnected = powerConnected || state.electrical != null,
            cop = state.cop?.cop ?: state.sideCop,
            coolingKw = state.cop?.coolingCapacityKw,
            heatingKw = state.condCapacityKw,
            // Laskettu kylmäaineen lämpötila paineesta on referenssiarvo.
            evaporationTempC = state.cop?.evaporationTempC,
            condensingTempC = state.cop?.condensingTempC,
            superheatK = state.cop?.superheatK,
            subcoolingK = state.cop?.subcoolingK,
            evapSide = if (evapAir) "air" else "water",
            condSide = "water",
            equipmentType = if (evapAir) "air_to_water_hp" else "water_to_water_hp",
            heatingMode = state.heatingMode,
            evapPanel = R1CircuitSidePanel(
                medium = if (evapAir) "air" else "water",
                inValue = if (evapAir) sensors.evapAirInC else sensors.evapInC,
                outValue = if (evapAir) sensors.evapAirOutC else sensors.evapOutC,
                coilValue = sensors.evapCoilC ?: sensors.tCoilC,
                flowValue = if (evapAir) sensors.evapAirFlowM3h else sensors.evapWaterFlowLpm,
                flowUnit = if (evapAir) "m³/h" else "l/min",
                flowCaption = if (evapAir) "ILMAMÄÄRÄ" else "VIRTAAMA",
            ),
            condPanel = R1CircuitSidePanel(
                medium = "water",
                inValue = sensors.condInC,
                outValue = sensors.condOutC,
                coilValue = sensors.condCoilC,
                flowValue = sensors.condWaterFlowLpm,
                flowUnit = "l/min",
                flowCaption = "VIRTAAMA",
            ),
            saturationAtGauge = { barGauge, high ->
                runCatching {
                    properties?.saturationTemperature(
                        fluid,
                        barGauge + 1.01325,
                        bubble = high,
                    )
                }.getOrNull()
            },
        )

        circuitView.update(model)
        // Koko näkymä lukee samat tiedot omasta näkymästään.
        R1CircuitState.model = model
    }

    /** Päivittää kylmäaineen määrän näytölle. */
    private fun refreshChargeStatus() {
        val scale = engine?.state?.value?.scale ?: return
        chargeStatus.text = "Järjestelmässä: ${format(scale.netKg ?: 0.0, 2)} kg" +
            " · Lisätty ${format(scale.addedKg, 2)} kg" +
            " · Talteen ${format(scale.recoveredKg, 2)} kg"
        pill(chargeStatus, Tone.NEUTRAL)
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla. */
    private fun format(value: Double, decimals: Int): String =
        String.format(Locale.US, "%.${decimals}f", value)

    /** Muotoilee kellonajan muotoon HH:mm:ss. */
    private fun formatClock(millis: Long): String =
        java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date(millis))

    private companion object {
        /** Synkkitävyys millisekunteina. */
        const val SYNC_INTERVAL_MS = 10_000L

        /** Sydämentyksen väli millisekunteina. */
        const val HEARTBEAT_INTERVAL_MS = 45_000L
    }
}
