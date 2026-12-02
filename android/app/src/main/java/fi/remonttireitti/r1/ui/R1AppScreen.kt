package fi.remonttireitti.r1.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.BuildConfig
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.measurement.AirDuct
import fi.remonttireitti.r1.measurement.AirFlowDirection
import fi.remonttireitti.r1.measurement.AirFlowShape
import fi.remonttireitti.r1.measurement.ChargeAction
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.PressureSource
import fi.remonttireitti.r1.measurement.LogPhAvailability
import fi.remonttireitti.r1.measurement.PressureTest
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.measurement.MeasurementPositions
import fi.remonttireitti.r1.measurement.MeasurementPlan
import fi.remonttireitti.r1.measurement.MeasurementSlot
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.measurement.R1_POWER_FACTOR_DEFAULT
import fi.remonttireitti.r1.measurement.R1_PHASE_COUNT
import fi.remonttireitti.r1.measurement.R1_THREE_PHASE_FACTOR
import fi.remonttireitti.r1.measurement.R1_VOLTAGE_SINGLE_PHASE
import fi.remonttireitti.r1.measurement.R1_VOLTAGE_THREE_PHASE
import fi.remonttireitti.r1.measurement.ReliabilityNotice
import fi.remonttireitti.r1.measurement.SensorLinkStatus
import fi.remonttireitti.r1.measurement.SensorStability
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.report.ReportConfig
import fi.remonttireitti.r1.report.ReportKind
import fi.remonttireitti.r1.report.ServiceReport
import fi.remonttireitti.r1.data.R1Customer
import fi.remonttireitti.r1.data.R1SideType
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.MeasuredChannel
import fi.remonttireitti.r1.testo.TestoCandidate
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import fi.remonttireitti.r1.ui.theme.R1Colors
import fi.remonttireitti.r1.ui.theme.ThemeMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tablet-sovelluksen päänäkymä.
 *
 * Tabletti on välittäjä mittarien (Testo, Shelly/ESP32) ja bc-smartappin
 * välillä. Neljä välilehteä: Mittaus, Laitteet, Tulokset ja Asetukset.
 * Projektin asetukset näytetään lukutilassa. Diagnoosi tulee palvelimelta.
 */
@Composable
fun R1AppScreen(
    state: AppState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onStartMeasurement: () -> Unit,
    onStopMeasurement: () -> Unit,
    onSelectProject: (String?) -> Unit,
    onRefreshProjects: () -> Unit = {},
    onHeatingModeChange: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onChannelSlotChange: (String, String?) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
    onRefrigerantChange: (String) -> Unit,
    onSaveRefrigerant: () -> Unit,
    onElectricalSourceChange: (ElectricalSource) -> Unit,
    onShellyHostChange: (String) -> Unit,
    onShellySubnetChange: (String) -> Unit,
    onScanShelly: () -> Unit,
    onSaveElectricalMeter: () -> Unit,
    onManualElectricalChange: (Double?, Double?, Double?, Double?) -> Unit,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
    onReferenceCopChange: (Double) -> Unit,
    onScaleWeightChange: (Double?) -> Unit,
    onScaleZeroChange: (Double?) -> Unit,
    onChargeChange: (ChargeAction, Double) -> Unit,
    onTestoHostChange: (String?) -> Unit,
    onTestoScan: () -> Unit,
    onTestoCandidateSelect: (TestoCandidate) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onReportKindChange: (ReportKind) -> Unit,
    onReportConfigChange: (ReportConfig) -> Unit,
    onStartReport: () -> Unit,
    onStopReport: () -> Unit,
    onSaveReport: () -> Unit,
    onDeleteReport: (String) -> Unit,
    onExportReport: (ServiceReport) -> Unit,
    onOpenUpdate: (String) -> Unit,
    onCheckUpdate: () -> Unit,
    onPressureSourceChange: (PressureSource) -> Unit,
    onZeroEspPressure: () -> Unit,
    onSetTestPressureChannels: (Boolean, Boolean) -> Unit = { _, _ -> },
) {
    // Sovellusta voi käyttää vain kirjautuneena: näytteet tallentuvat
    // bc-smartappiin ja laite liitetään yrityksen laitteeksi.
    if (!state.loggedIn) {
        LoginScreen(state = state, onLogin = onLogin)
        return
    }

    var tab by rememberSaveable { mutableStateOf(AppTab.Live) }
    var settingsTab by rememberSaveable { mutableStateOf(SettingsTab.Measurement) }
    var showProjectPicker by rememberSaveable { mutableStateOf(false) }
    var openDeviceName by rememberSaveable { mutableStateOf("") }
    val openDevice = openDeviceName.takeIf { it.isNotEmpty() }?.let { name ->
        runCatching { DeviceTarget.valueOf(name) }.getOrNull()
    }
    var resultsPane by rememberSaveable { mutableStateOf(ResultsPane.Trend) }

    val selectedProject = state.projects.firstOrNull { it.id == state.projectId }
    val testKind = PressureTest.kindOf(selectedProject)

    // Log p-h -kaavio näytetään vasta, kun kaikki sen piirtämiseksi
    // tarvittavat mittaukset ovat olemassa. Osittainen kaavio olisi
    // harhaanjohtava. Tiiveys- ja tyhjiöintikokeessa kaaviota ei näytetä.
    val logPhReady = testKind == null && LogPhAvailability.canDraw(state.effectiveSensors)
    LaunchedEffect(logPhReady, testKind) {
        if ((!logPhReady && resultsPane == ResultsPane.LogPh) || testKind != null) {
            resultsPane = ResultsPane.Trend
        }
    }

    LaunchedEffect(showProjectPicker) {
        if (showProjectPicker) onRefreshProjects()
    }

    if (showProjectPicker) {
        ProjectPickerPage(
            state = state,
            onSelectProject = { id ->
                onSelectProject(id)
                showProjectPicker = false
            },
            onBack = { showProjectPicker = false },
        )
        return
    }

    fun openDeviceCard(target: DeviceTarget) {
        tab = AppTab.Devices
        openDeviceName = target.name
    }

    Column(modifier = Modifier.fillMaxSize().background(R1Colors.BgPage)) {
        WebTopBar(
            state = state,
            onSelectProject = onSelectProject,
            onRefreshProjects = onRefreshProjects,
            onToggleRecording = { if (state.recordingActive) onStopRecording() else onStartRecording() },
            onHeatingModeChange = onHeatingModeChange,
            onToggleTheme = {
                onThemeModeChange(if (state.themeMode.isDark) ThemeMode.LIGHT else ThemeMode.DARK)
            },
            onOpenUpdate = { state.updateAvailable?.let { onOpenUpdate(it.apkUrl) } },
            onOpenTesto = { openDeviceCard(DeviceTarget.Testo) },
            onOpenElectrical = { openDeviceCard(DeviceTarget.Electrical) },
            onOpenCloud = { openDeviceCard(DeviceTarget.Cloud) },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                AppTab.Live -> Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (testKind != null && selectedProject != null) {
                            PressureTestLivePage(
                                state = state,
                                project = selectedProject,
                                kind = testKind,
                                onSetPressureChannels = onSetTestPressureChannels,
                                onOpenProject = { showProjectPicker = true },
                            )
                        } else {
                            LivePage(
                                state = state,
                                onOpenProject = { showProjectPicker = true },
                                onOpenDevice = { openDeviceCard(it) },
                                onManualSensorChange = onManualSensorChange,
                            )
                        }
                    }
                    RecordingActionBar(
                        recordingActive = state.recordingActive,
                        caption = state.recordingCaption(),
                        onStart = onStartRecording,
                        onStop = onStopRecording,
                    )
                }
                AppTab.Results -> ScrollablePage {
                    if (testKind != null && selectedProject != null) {
                        PressureTestResultsPage(
                            project = selectedProject,
                            kind = testKind,
                            history = state.history,
                        )
                    } else {
                        val panes = buildList {
                            add(ResultsPane.Trend)
                            add(ResultsPane.Assessment)
                            if (logPhReady) add(ResultsPane.LogPh)
                        }
                        SegmentStrip(
                            labels = panes.map { it.label },
                            selected = panes.indexOf(resultsPane).coerceAtLeast(0),
                            onSelect = { resultsPane = panes[it] },
                        )
                        when (resultsPane) {
                            ResultsPane.Trend -> TrendCombinedChartCard(history = state.history)
                            ResultsPane.Assessment -> DiagnosticsView(state = state)
                            ResultsPane.LogPh -> LogPhPage(state = state)
                        }
                    }
                }
                AppTab.Devices -> ScrollablePage {
                    DeviceCards(
                        state = state,
                        open = openDevice,
                        onOpen = { openDeviceName = it?.name.orEmpty() },
                        onTestoHostChange = onTestoHostChange,
                        onTestoScan = onTestoScan,
                        onTestoCandidateSelect = onTestoCandidateSelect,
                        onElectricalSourceChange = onElectricalSourceChange,
                        onManualElectricalChange = onManualElectricalChange,
                        onReferenceCopChange = onReferenceCopChange,
                        onShellyHostChange = onShellyHostChange,
                        onShellySubnetChange = onShellySubnetChange,
                        onScanShelly = onScanShelly,
                        onSaveElectricalMeter = onSaveElectricalMeter,
                        onChannelRoleChange = onChannelRoleChange,
                        onChannelSlotChange = onChannelSlotChange,
                        onAirDuctChange = onAirDuctChange,
                        onPressureSourceChange = onPressureSourceChange,
                        onZeroEspPressure = onZeroEspPressure,
                    )
                }
                AppTab.Settings -> ScrollablePage {
                    SettingsTabStrip(selected = settingsTab, onSelect = { settingsTab = it })
                    when (settingsTab) {
                        SettingsTab.Measurement -> {
                            ProjectFactsCard(state = state)
                            ConfigPanel(
                                state = state,
                                onRefrigerantChange = onRefrigerantChange,
                                onSaveRefrigerant = onSaveRefrigerant,
                            )
                            MeasurementActions(
                                state = state,
                                onStart = onStartMeasurement,
                                onStop = onStopMeasurement,
                            )
                        }
                        SettingsTab.Charge -> ChargePanel(
                            state = state,
                            onScaleWeightChange = onScaleWeightChange,
                            onScaleZeroChange = onScaleZeroChange,
                            onChargeChange = onChargeChange,
                        )
                        SettingsTab.Reports -> ReportPanel(
                            state = state,
                            onKindChange = onReportKindChange,
                            onConfigChange = onReportConfigChange,
                            onStart = onStartReport,
                            onStop = onStopReport,
                            onSave = onSaveReport,
                            onDelete = onDeleteReport,
                            onExport = onExportReport,
                        )
                        SettingsTab.User -> {
                            ThemeCard(state = state, onThemeModeChange = onThemeModeChange)
                            UpdateCard(
                                state = state,
                                onCheckUpdate = onCheckUpdate,
                                onOpenUpdate = onOpenUpdate,
                            )
                            DeviceInfoCard(state = state, onSwitchUser = onLogout)
                        }
                    }
                }
            }
        }

        // Puhelimella tila (tallennus, jako, jonossa) on yläpalkin pilleissä.
        if (!isCompactWidth() && !isCompactHeight()) WebStatusStrip(state = state)
        WebBottomNav(selected = tab, onSelect = { tab = it })
    }
}

/** Tulokset-välilehden osiot. Log p-h vain, kun kaavio on piirrettävissä. */
private enum class ResultsPane(val label: String) {
    Trend("Trendi"),
    Assessment("Arvio"),
    LogPh("Log p-h"),
}

/**
 * Laitteet omina kortteinaan.
 *
 * Kiinni oleva kortti näyttää vain nimen ja tilan. Käsinsyöttö on
 * Mittaus-välilehden pisteissä, ei tässä.
 */
@Composable
private fun DeviceCards(
    state: AppState,
    open: DeviceTarget?,
    onOpen: (DeviceTarget?) -> Unit,
    onTestoHostChange: (String?) -> Unit,
    onTestoScan: () -> Unit,
    onTestoCandidateSelect: (TestoCandidate) -> Unit,
    onElectricalSourceChange: (ElectricalSource) -> Unit,
    onManualElectricalChange: (Double?, Double?, Double?, Double?) -> Unit,
    onReferenceCopChange: (Double) -> Unit,
    onShellyHostChange: (String) -> Unit,
    onShellySubnetChange: (String) -> Unit,
    onScanShelly: () -> Unit,
    onSaveElectricalMeter: () -> Unit,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onChannelSlotChange: (String, String?) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
    onPressureSourceChange: (PressureSource) -> Unit,
    onZeroEspPressure: () -> Unit,
) {
    fun toggle(target: DeviceTarget) {
        onOpen(if (open == target) null else target)
    }
    CollapsibleDeviceCard(
        title = "Testo Smart",
        status = if (state.testoConnected) state.testoStatusText else "Ei yhteyttä",
        tone = if (state.testoConnected) ReadyTone.Ready else ReadyTone.Missing,
        expanded = open == DeviceTarget.Testo,
        onToggle = { toggle(DeviceTarget.Testo) },
    ) {
        TestoSourceBlock(
            state = state,
            onTestoHostChange = onTestoHostChange,
            onTestoScan = onTestoScan,
            onTestoCandidateSelect = onTestoCandidateSelect,
        )
        Spacer(modifier = Modifier.height(12.dp))
        ProbePanel(
            state = state,
            onChannelRoleChange = onChannelRoleChange,
            onChannelSlotChange = onChannelSlotChange,
            onAirDuctChange = onAirDuctChange,
        )
        Spacer(modifier = Modifier.height(12.dp))
        ProjectPointsPanel(state = state)
    }
    val meterReady = state.powerConnected || state.shellyConnected
    CollapsibleDeviceCard(
        title = "Sähkömittari",
        status = when {
            state.powerConnected -> "ESP32-mittasalkku"
            state.shellyConnected -> "Shelly ${state.shellyHost}".trim()
            else -> "Ei yhteyttä"
        },
        tone = if (meterReady) ReadyTone.Ready else ReadyTone.Missing,
        expanded = open == DeviceTarget.Electrical,
        onToggle = { toggle(DeviceTarget.Electrical) },
    ) {
        WebHintText(
            "Lähde, osoite ja haku tallennetaan projektiin, koska web ei ole lähiverkossa. " +
                "Syöttövaihe tulee web-projektista.",
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        ClampCheckPanel(
            electrical = state.electrical,
            threePhase = state.supplyPhase.usesThreeMeters,
            measuresPhases = state.electricalSource.measuresPhases,
        )
        Spacer(modifier = Modifier.height(8.dp))
        ElectricalPanel(
            state = state,
            onElectricalSourceChange = onElectricalSourceChange,
            onManualElectricalChange = onManualElectricalChange,
            onReferenceCopChange = onReferenceCopChange,
            onShellyHostChange = onShellyHostChange,
            onShellySubnetChange = onShellySubnetChange,
            onScanShelly = onScanShelly,
            onSaveElectricalMeter = onSaveElectricalMeter,
        )
    }
    val pressureReading = state.espPressure
    val selectedProject = state.projects.firstOrNull { it.id == state.projectId }
    val isIlp = selectedProject?.equipmentType == "air_to_air_hp"
    val pressureFault = pressureReading?.let { it.lowFault || it.highFault || it.supplyFault } == true
    CollapsibleDeviceCard(
        title = "ESP32-paineanturit",
        status = espPressureStatus(pressureReading, state.espPressureConnected),
        tone = when {
            state.espPressureConnected && !pressureFault -> ReadyTone.Ready
            state.espPressureConnected -> ReadyTone.Missing
            else -> ReadyTone.Missing
        },
        expanded = open == DeviceTarget.EspPressure,
        onToggle = { toggle(DeviceTarget.EspPressure) },
    ) {
        EspPressureCard(
            state = state,
            onPressureSourceChange = onPressureSourceChange,
            onZeroEspPressure = onZeroEspPressure,
        )
    }
    CollapsibleDeviceCard(
        title = "ESP32-lämpöanturit",
        status = espTempStatus(pressureReading, state.espPressureConnected),
        tone = when {
            state.espPressureConnected &&
                listOf(
                    pressureReading?.tSuctionC,
                    pressureReading?.tDischargeC,
                    pressureReading?.tExpansionOutC,
                    pressureReading?.tLiquidC,
                    pressureReading?.tEvapInC,
                    pressureReading?.tEvapOutC,
                    pressureReading?.tCondInC,
                    pressureReading?.tCondOutC,
                ).any { it != null } -> ReadyTone.Ready
            state.espPressureConnected -> ReadyTone.Missing
            else -> ReadyTone.Missing
        },
        expanded = open == DeviceTarget.EspTemp,
        onToggle = { toggle(DeviceTarget.EspTemp) },
    ) {
        WebHintText(
            "Samassa UDP-paketissa kuin paineet: kylmäaineen PT1000-anturit ja etäsolmujen väliaineen tulo ja lähtö.",
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            espTempLine(if (isIlp) "T1 · paksu putki" else "Imuputki", pressureReading?.tSuctionC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        Text(
            espTempLine(if (isIlp) "T2 · ohut putki" else "Paisuntaventtiilin jälkeen", pressureReading?.tExpansionOutC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        Text(
            espTempLine(if (isIlp) "T3 · kenno" else "Nesteputki", pressureReading?.tLiquidC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        Text(
            espTempLine(if (isIlp) "T4 · puhallus · ulko" else "Kuumakaasu", pressureReading?.tDischargeC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        Text(
            espTempLine(if (isIlp) "T5 · ${if (state.heatingMode) "Lauhdutin" else "Höyrystin"}: sisäyksikön ilma sisään" else "Höyrystin sisään", pressureReading?.tEvapInC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        Text(
            espTempLine(if (isIlp) "T6 · ${if (state.heatingMode) "Lauhdutin" else "Höyrystin"}: sisäyksikön ilma ulos" else "Höyrystin ulos", pressureReading?.tEvapOutC),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
        )
        if (!isIlp) {
            Text(
                espTempLine("Lauhdutin sisään", pressureReading?.tCondInC),
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
            )
            Text(
                espTempLine("Lauhdutin ulos", pressureReading?.tCondOutC),
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
            )
        }
    }
    CollapsibleDeviceCard(
        title = "Pilvi / bc-smartapp",
        status = if (state.cloudConnected) {
            "Yhteydessä"
        } else if (state.pendingUpload > 0) {
            "Ei yhteyttä · ${state.pendingUpload} jonossa"
        } else {
            "Ei yhteyttä"
        },
        tone = if (state.cloudConnected) ReadyTone.Ready else ReadyTone.Missing,
        expanded = open == DeviceTarget.Cloud,
        onToggle = { toggle(DeviceTarget.Cloud) },
    ) {
        WebHintText(
            "Tabletti välittää lukemat bc-smartappiin. Tallennus projektiin aloitetaan Mittaus-välilehdeltä. " +
                "Ilman nettiä lukemat jäävät tablettiin ja lähtevät myöhemmin.",
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
        )
        if (state.pendingUpload > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Jonossa ${state.pendingUpload} näytettä.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Warning,
            )
        }
        state.lastHeartbeatAt?.let { at ->
            Text(
                "Viimeisin yhteys ${formatTime(at)}",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
        }
        FriendlyErrorBlock(state.syncError, ErrorPlace.Cloud)
        FriendlyErrorBlock(state.heartbeatError, ErrorPlace.Cloud)
        FriendlyErrorBlock(state.deviceError, ErrorPlace.Cloud)
        state.uploadHint?.let { hint ->
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = R1Colors.Warning)
        }
    }
    CollapsibleDeviceCard(
        title = "Taustakäynti",
        status = "Akun optimointi",
        tone = ReadyTone.Idle,
        expanded = open == DeviceTarget.Battery,
        onToggle = { toggle(DeviceTarget.Battery) },
    ) {
        BatteryOptimizationBlock()
    }
}

/**
 * ESP32-paineanturit: yhteys, syöttö, vika ja ilmanpainenollaus.
 *
 * Nollaus ei lähde käyntiin itsestään. Käyttäjä vahvistaa, että anturit
 * ovat irti ja ilmanpaineessa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EspPressureCard(
    state: AppState,
    onPressureSourceChange: (PressureSource) -> Unit,
    onZeroEspPressure: () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    var sourceOpen by remember { mutableStateOf(false) }
    val reading = state.espPressure
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Nollaa anturit") },
            text = { Text("Varmista, että anturit ovat irti ja ilmanpaineessa") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        onZeroEspPressure()
                    },
                ) { Text("Nollaa") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text("Peruuta") }
            },
        )
    }
    Text(
        "Jos Testo-paineanturi on paikallaan, käytetään valittua lähdettä. " +
            "Muuten matala- ja korkeapaine tulevat ESP32:sta.",
        style = MaterialTheme.typography.bodyMedium,
        color = R1Colors.TextMuted,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text("Lähde", style = MaterialTheme.typography.labelSmall)
    ExposedDropdownMenuBox(expanded = sourceOpen, onExpandedChange = { sourceOpen = it }) {
        OutlinedTextField(
            value = state.pressureSource.label,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = sourceOpen, onDismissRequest = { sourceOpen = false }) {
            PressureSource.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        onPressureSourceChange(option)
                        sourceOpen = false
                    },
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        espSupplyText(reading?.supplyVolts),
        style = MaterialTheme.typography.bodyMedium,
        color = R1Colors.Text,
    )
    if (reading != null) {
        Text(
            espPressureFaultText(reading),
            style = MaterialTheme.typography.bodyMedium,
            color = if (reading.lowFault || reading.highFault || reading.supplyFault) {
                R1Colors.Warning
            } else {
                R1Colors.TextMuted
            },
        )
    }
    Text(
        pressureZeroLabel(reading?.zeroed == true, reading?.zeroAtEpochSeconds),
        style = MaterialTheme.typography.bodyMedium,
        color = R1Colors.Text,
    )
    state.espZeroMessage?.let { message ->
        Text(message, style = MaterialTheme.typography.bodyMedium, color = R1Colors.Warning)
    }
    Spacer(modifier = Modifier.height(8.dp))
    WebGhostButton(
        text = "Nollaa anturit",
        onClick = { confirm = true },
        enabled = state.espPressureConnected && !state.espZeroing,
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Sivun sisältö vieritettävänä.
 *
 * @param content sivun sisältö
 */
@Composable
private fun ScrollablePage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isCompactWidth()) 12.dp else 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (isCompactWidth()) 12.dp else 14.dp),
        content = content,
    )
}


/**
 * Diagnoosi omana sivuna.
 *
 * Arvioon kuuluvat myös mittauksen luotettavuus.
 *
 * @param state sovelluksen tila
 */
@Composable
private fun DiagnosticsView(state: AppState) {
    // Antureiden luotettavuus: Testo-lämpötiloilla tulos on yli 80 %.
    if (ReliabilityNotice.testoTemperatureConnected(state.channelRoles, state.sensors)) {
        PanelCard(title = "MITTAUKSEN LUOTETTAVUUS") {
            Text(
                ReliabilityNotice.TESTO,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }
    }
    DiagnosticsPanel(
        assessments = state.assessments,
        source = state.assessmentSource,
    )
}


/**
 * Mittauksen käynnistys ja pysäytys sekä laskennan varoitukset.
 *
 * @param state sovelluksen tila
 * @param onStart mittauksen aloitus
 * @param onStop mittauksen lopetus
 */
@Composable
private fun MeasurementActions(
    state: AppState,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    PanelCard(title = "Live-lähetys") {
        val project = state.projects.firstOrNull { it.id == state.projectId }
        // Mittauskokoonpanon ollessa mitattavat paikat ovat sen paikat,
        // muuten mitattavat pisteet tulevat projektin roolilistasta.
        val plan = state.measurementPlan
        val missing: List<String> = when {
            plan != null -> ProjectRequirements.missingSlots(plan, state.sensors).map { it.label }
            project != null -> ProjectRequirements.missing(
                project,
                state.channelRoles,
                state.sensors,
            ).map { it.label }
            else -> emptyList()
        }
        val blocked = !state.measuring && project != null && missing.isNotEmpty()

        if (blocked) {
            Text(
                "Tallennusta ei aloiteta, ennen kuin projektin anturit ovat paikallaan. " +
                    "Puuttuu: ${missing.joinToString(", ")}.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (state.measuring && !state.hasSensorData) {
            Text(
                "Ei anturidataa. Live-lähetys on käynnissä, mutta Testo ei lähetä lukemia. " +
                    "Tallennus projektiin on eri asia ja näkyy yläreunassa.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Warning,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = if (state.measuring) onStop else onStart,
            enabled = !blocked,
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.measuring) R1Colors.Danger else R1Colors.Primary,
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(
                if (state.measuring) "Pysäytä live-lähetys" else "Käynnistä live-lähetys",
                maxLines = 2,
            )
        }

        state.cop?.warnings?.takeIf { it.isNotEmpty() }?.let { warnings ->
            Spacer(modifier = Modifier.height(8.dp))
            Column {
                warnings.take(3).forEach { warning ->
                    Text(
                        "• $warning",
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.Warning,
                    )
                }
            }
        }
    }
}


/**
 * Teeman valinta asetusnäkymässä.
 *
 * Vaalea teema on tarkoitettu kirkkaaseen työtilaan ja tumma hämärään.
 * Valinta tallennetaan laitteelle, joten se säilyy käynnistysten yli.
 *
 * @param state sovelluksen tila
 * @param onThemeModeChange teeman vaihto
 */
@Composable
private fun ThemeCard(
    state: AppState,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    WebCard {
        WebSectionHead(
            kicker = "Ulkoasu",
            title = "Teema",
            subtitle = "Vaalea näyttää parhaiten kirkkaassa, tumma hämärässä",
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeMode.entries.forEach { mode ->
                val selected = state.themeMode == mode
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) R1Colors.BgSubtle else R1Colors.BgMuted)
                        .border(
                            1.dp,
                            if (selected) R1Colors.Primary else R1Colors.Border,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable { onThemeModeChange(mode) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WebDot(selected, size = 8)
                    Text(
                        text = if (mode == ThemeMode.LIGHT) "Vaalea" else "Tumma",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) R1Colors.Text else R1Colors.TextMuted,
                    )
                }
            }
        }
    }
}

/**
 * Sovelluksen versio ja päivityksen tarkistus.
 *
 * Näyttää asennetun version ja antaa tarkistaa, onko palvelimella uudempi
 * julkaistu versio. Jos sellainen löytyy, se voidaan ladata suoraan.
 *
 * @param state sovelluksen tila
 * @param onCheckUpdate päivityksen tarkistus
 * @param onOpenUpdate uuden version lataus
 */
@Composable
private fun UpdateCard(
    state: AppState,
    onCheckUpdate: () -> Unit,
    onOpenUpdate: (String) -> Unit,
) {
    WebCard {
        WebSectionHead(
            kicker = "Sovellus",
            title = "Päivitys",
            subtitle = "Asennettu versio ${BuildConfig.VERSION_NAME}",
            alwaysShowSubtitle = true,
        )
        Spacer(modifier = Modifier.height(12.dp))
        WebGhostButton(
            text = "Tarkista päivitykset",
            onClick = onCheckUpdate,
            modifier = Modifier.fillMaxWidth(),
        )

        // Tarkistuksen tulos: ajan tasalla, uusi versio tai virhe.
        state.updateCheckMessage?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }

        // Saatavilla oleva versio: pääkohdat ja latausnappi.
        state.updateAvailable?.let { update ->
            update.notes?.let { notes ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            WebPrimaryButton(
                text = "Lataa uusi versio",
                onClick = { onOpenUpdate(update.apkUrl) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Laitteen tunnukset ja käyttäjähallinta.
 *
 * Oletukseltaan tiivistetty: laitteen nimi, kirjautunut käyttäjä ja
 * yhteyden tila ovat näkyvissä, laitteen tunnus avataan tarvittaessa.
 *
 * @param state sovelluksen tila
 * @param onSwitchUser vaihda käyttäjä (poistaa vain kirjautumistiedot)
 */@Composable
private fun DeviceInfoCard(
    state: AppState,
    onSwitchUser: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.HeaderSurface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .clickable { expanded = !expanded }
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tämä laite",
                    style = MaterialTheme.typography.titleSmall,
                    color = R1Colors.HeaderText,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (expanded) "▲" else "▼",
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.HeaderSub,
                )
            }
            Text(
                state.deviceName,
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.HeaderText,
                fontWeight = FontWeight.Medium,
            )

            // Kirjautunut käyttäjä ja yhteyden tila bc-smartappiin.
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                state.userEmail ?: "Ei kirjautunut",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.HeaderTextSoft,
            )
            StatusLine(
                label = "bc-smartappi",
                ok = state.cloudConnected,
                detail = if (state.cloudConnected) {
                    buildString {
                        append("Yhdistetty")
                        state.lastHeartbeatAt?.let { append(" · ${formatTime(it)}") }
                    }
                } else {
                    "Ei yhdistetty bc-smartappiin"
                },
            )
            // Rekisteröinnin virhe näytetään, jottei virhe jää arvailuun.
            FriendlyErrorBlock(state.deviceError, ErrorPlace.Cloud)
            FriendlyErrorBlock(state.heartbeatError, ErrorPlace.Cloud)

            Spacer(modifier = Modifier.height(10.dp))

            // Käyttäjän vaihto: poistaa vain kirjautumistiedot, ei laitteen
            // avainta, anturirooleja tai Testo-lähdettä.
            OutlinedButton(
                onClick = onSwitchUser,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = R1Colors.HeaderTextSoft),
                border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.HeaderSurface),
            ) {
                Text("Vaihda käyttäjä")
            }

            if (!expanded) return@Column

            Text(
                state.hardwareId,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = R1Colors.HeaderSub,
            )
            Spacer(modifier = Modifier.height(8.dp))
            StatusLine(
                label = "Testo Smart",
                ok = state.testoConnected,
                detail = buildString {
                    append(state.testoStatusText)
                    state.testoHost?.let { append(" · $it") }
                    state.testoTransport?.let { append(" · $it") }
                },
            )
            StatusLine(
                label = "Sähkömittaus",
                ok = state.powerConnected,
                detail = if (state.powerConnected) "ESP32" else "ei yhteyttä",
            )
            if (state.deviceScope.isNotBlank()) {
                Text(
                    state.deviceScope,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.HeaderSub,
                )
            }
        }
    }
}

/** Yhteyden tilarivi. */
@Composable
private fun StatusLine(label: String, ok: Boolean, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (ok) R1Colors.Success else R1Colors.HeaderSub),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.HeaderTextSoft,
            )
        }
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.HeaderSub,
        )
    }
}

/**
 * Akun optimoinnin poisto.
 *
 * Laite on kohteessa viikon ilman ylläpitäjää, joten Android ei saa
 * katkaista sovellusta taustalla eikä palvelua tappaa akun säästyksestä.
 * Asetus on käyttäjän kerran napsautettava.
 */
@Composable
private fun BatteryOptimizationBlock() {
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Taustakäynti", style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Jätä sovellus akun optimoinnin ulkopuolelle. Silloin mittaus " +
                "jatkuu, vaikka laite olisi kytkeytyön tai näyttö pimeä, " +
                "eikä järjestelmä katkaise mittausta.",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
        Spacer(modifier = Modifier.height(8.dp))
        WebGhostButton(
            text = "Poista akun optimointi",
            onClick = { openBatteryOptimizationSettings(context) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Avaa järjestelmän asetuksen, jossa sovellus voidaan poistaa akun
 * optimoinnin ulkopuolelle.
 *
 * Ensin yritetään omaa sovellusta koskeva pyyntö. Jos laite ei tue sitä,
 * avataan asetuslistalla, josta käyttäjä valitsee sovelluksen itse.
 *
 * @param context konteksti
 */
private fun openBatteryOptimizationSettings(context: Context) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )
    val started = runCatching { context.startActivity(direct) }.isSuccess
    if (started) return
    runCatching {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}

/**
 * Testo Smart -lähteen valinta.
 *
 * Anturidata luetaan Testo Smart -sovelluksesta lähiverkossa. Jos Testo
 * Smart pyörii samalla laitteella, riittää 127.0.0.1. Sovellus on pidettävä
 * etualanalla koko mittauksen ajan.
 *
 * Kun Testo on yhteydessä, osoitekenttä ja napit piilotetaan: näkyvissä on
 * vain tila ja "Vaihda lähde" -nappi.
 */
@Composable
private fun TestoSourceBlock(
    state: AppState,
    onTestoHostChange: (String?) -> Unit,
    onTestoScan: () -> Unit,
    onTestoCandidateSelect: (TestoCandidate) -> Unit,
) {
    var draft by remember { mutableStateOf(state.testoManualHost.orEmpty()) }
    // Käyttäjän pyyntö avata lähdekenttä uudelleen.
    var formOpen by remember { mutableStateOf(false) }

    val sourceLine = buildString {
        append("Lähde: ${state.testoSource}")
        state.testoHost?.let { append(" · $it") }
        state.testoTransport?.let { append(" · $it") }
        state.testoAppVersion?.let { append(" · Testo $it") }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text("Testo Smart -lähde", style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            "Anturit luetaan Testo Smart -sovelluksesta lähiverkossa. " +
                "Jos Testo Smart pyörii samalla laitteella, riittää 127.0.0.1. " +
                "Sovellus on pidettävä etualanalla koko mittauksen ajan.",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (state.testoConnected && !formOpen) {
            // Yhdetetty: vain kompakti tila ja lähdenvaihto.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        state.testoStatusText,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (state.testoConnected) R1Colors.Success else R1Colors.Warning,
                    )
                    Text(
                        sourceLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = R1Colors.TextSubtle,
                    )
                }
                OutlinedButton(
                    onClick = { formOpen = true },
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text("Vaihda lähde")
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Testo Smart -osoite") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { onTestoHostChange(draft) },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(52.dp),
                ) {
                    Text("Yhdistä")
                }
                OutlinedButton(
                    onClick = {
                        draft = ""
                        onTestoHostChange(null)
                    },
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(52.dp),
                ) {
                    Text("Hae autom.")
                }
                OutlinedButton(
                    onClick = onTestoScan,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.height(52.dp),
                    enabled = !state.testoScanning,
                ) {
                    Text(if (state.testoScanning) "Skannaa…" else "Skannaa")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                sourceLine,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )

            if (state.testoConnected) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { formOpen = false },
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text("Piilota lähdekenttä")
                }
            }
        }

        FriendlyErrorBlock(state.testoError, ErrorPlace.Testo)

        // Lähiverkosta löydetyt Testo Smart -sovellukset. Samassa lähiverkossa
        // voi olla kaksi sovellusta, joten käyttäjä valitsee oikean anturien
        // perusteella eikä mittaus peri väärän laitteen arvoja.
        if (state.testoCandidates.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                if (state.testoCandidates.size > 1) {
                    "Lähiverkossa on ${state.testoCandidates.size} Testo Smart -sovellusta. " +
                        "Valitse se, jonka antureista haluat mitata."
                } else {
                    "Lähiverkosta löytyi Testo Smart -sovellus."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.testoCandidates.size > 1) R1Colors.Warning else R1Colors.TextMuted,
            )
            for (candidate in state.testoCandidates) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(candidate.label, style = MaterialTheme.typography.bodySmall)
                        if (candidate.probes.isNotEmpty()) {
                            Text(
                                candidate.probes.joinToString(", ") { "${it.model} (${it.serial})" },
                                style = MaterialTheme.typography.labelSmall,
                                color = R1Colors.TextSubtle,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { onTestoCandidateSelect(candidate) },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(if (state.testoHost == candidate.host) "Käytössä" else "Yhdistä")
                    }
                }
            }
        }
    }
}

/**
 * Anturikanavat ja niiden roolit.
 *
 * Jokainen Testo Smart -kanava on oma mittauksensa, joten roolit
 * annetaan **kanavakohtaisesti**. Roolivalikko rajataan kanavan tyypin
 * mukaan: paineanturiin ei voi valita lämpötilaroolia.
 *
 * Kun verkkokäyttöliittymä on määritellyt mittauskokoonpanon, valinta on
 * mittauspaikka: paikka määrää mittausavaimen, jolla arvo lähetetään.
 *
 * Rivit ovat oletukseltaan kompakteja: roolivalitsin ja ilmanvirtauksen
 * mittauskohta näkyvät vain avatussa rivissä, ja vain yksi rivi kerrallaan
 * saa olla auki.
 */
@Composable
private fun ProbePanel(
    state: AppState,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onChannelSlotChange: (String, String?) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
) {
    // Vain yksi rivi kerrallaan auki - muuten mittausnäkymä täyttyy.
    var openKey by remember { mutableStateOf<String?>(null) }

    // Mittauskokoonpano tulee verkkokäyttöliittymästä: kun se on määritelty,
    // valitseva mittauspaikka korvaa roolivalinnan.
    val plan = state.measurementPlan
    val project = state.projects.firstOrNull { it.id == state.projectId }
    val evapSide = project?.let { R1SideType.fromValue(it.evapSideType) }
    val condSide = project?.let { R1SideType.fromValue(it.condSideType) }
    // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät ole
    // ILP-projektin rooleja. Muille laitetyypeille ne näkyvät.
    val isIlp = project?.equipmentType == "air_to_air_hp"
    val roles = ProjectRequirements.forProject(project, state.channelRoles)

    PanelCard(title = "Anturit") {
        WebHintText(
            if (plan != null) {
                "Avaa rivi (▼), niin saat valita kanavalle mittauspaikan " +
                    "ja määrittää ilmanvirtauksen mittauskohtan."
            } else {
                "Avaa rivi (▼), niin saat valita roolin ja määrittää ilmanvirtauksen mittauskohtan."
            },
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (state.testoProbes.isEmpty()) {
            Text(
                "Testo Smart -sovellus ei ole yhteydessä. " +
                    "Avaa Testo Smart tällä laitteella ja pidä se auki.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
            return@PanelCard
        }

        state.testoProbes.forEach { probe ->
            probe.channels.forEach { channel ->
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                ChannelRow(
                    probeModel = probe.model,
                    channel = channel,
                    role = roles[key],
                    slot = state.channelSlots[key]?.let { slotId ->
                        plan?.slotById(slotId)
                    },
                    plan = plan,
                    evapSide = evapSide,
                    condSide = condSide,
                    isIlp = isIlp,
                    duct = state.airDucts[key],
                    quality = state.channelQuality[key],
                    expanded = openKey == key,
                    onToggle = { openKey = if (openKey == key) null else key },
                    onRoleChange = { onChannelRoleChange(key, it) },
                    onSlotChange = { onChannelSlotChange(key, it) },
                    onDuctChange = { onAirDuctChange(key, it) },
                )
            }
        }
    }
}

/**
 * Yksi anturikanava: kompakti rivi, joka avautuu tarvittaessa.
 *
 * Live-arvo tulee suoraan viimeisestä Testo-lukemasta, joten arvo päivittyy
 * ilman että listaa rakennetaan uudelleen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChannelRow(
    probeModel: String,
    channel: MeasuredChannel,
    role: ProbeRole?,
    slot: MeasurementSlot?,
    plan: MeasurementPlan?,
    evapSide: R1SideType?,
    condSide: R1SideType?,
    isIlp: Boolean,
    duct: AirDuct?,
    quality: SensorLinkStatus? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRoleChange: (ProbeRole) -> Unit,
    onSlotChange: (String?) -> Unit,
    onDuctChange: (AirDuct) -> Unit,
) {
    var ductOpen by remember { mutableStateOf(false) }
    var roleOpen by remember { mutableStateOf(false) }

    // Roolit rajataan kanavan tyypin ja projektin väliaineen mukaan.
    // ILP-projektissa kennon T7/T8 eivät ole rooleja.
    val options = ProbeRole.entries.filter {
        (it == ProbeRole.None || it.kind == channel.kind) &&
            ProjectRequirements.allowsRole(it, evapSide, condSide, isIlp)
    }
    // Mittauspaikat rajataan samalla tavalla: paineanturiin ei voi valita
    // lämpötilapaikkaa.
    val slotOptions = plan?.slots.orEmpty()
        .filter { MeasurementPositions.meta(it.position)?.kind == channel.kind }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(R1Colors.BgMuted)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$probeModel · ${channel.name}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        channel.format(2),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        color = R1Colors.TextSecondary,
                        maxLines = 1,
                    )
                }
                Text(
                    when {
                        slot != null -> "Mittauspaikka: ${slot.label}"
                        role != null && role != ProbeRole.None -> "Rooli: ${role.label}"
                        else -> "Rooli: ei valittu"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
                if (quality != null) {
                    Text(
                        quality.text,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (quality.stability) {
                            SensorStability.Good -> R1Colors.Success
                            SensorStability.Unstable -> R1Colors.Warning
                            SensorStability.Lost -> R1Colors.Danger
                        },
                    )
                }
            }

            Text(
                if (expanded) "▲" else "▼",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
        }

        if (!expanded) return@Column

        Spacer(modifier = Modifier.height(8.dp))

        if (plan != null) {
            // Mittauspaikan valinta: käyttäjä valitsee kanavalle paikan,
            // joka määrää arvon mittausavaimen.
            ExposedDropdownMenuBox(
                expanded = roleOpen,
                onExpandedChange = { roleOpen = it },
            ) {
                OutlinedTextField(
                    value = slot?.label ?: "Valitse mittauspaikka",
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleOpen) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(),
                )
                ExposedDropdownMenu(
                    expanded = roleOpen,
                    onDismissRequest = { roleOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Ei mittauspaikkaa") },
                        onClick = {
                            onSlotChange(null)
                            roleOpen = false
                        },
                    )
                    slotOptions.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                onSlotChange(option.id)
                                roleOpen = false
                            },
                        )
                    }
                }
            }
        } else {
            ExposedDropdownMenuBox(
                expanded = roleOpen,
                onExpandedChange = { roleOpen = it },
            ) {
                OutlinedTextField(
                    value = role?.label ?: "Valitse rooli",
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = roleOpen) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(),
                )
                ExposedDropdownMenu(
                    expanded = roleOpen,
                    onDismissRequest = { roleOpen = false },
                ) {
                    options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                onRoleChange(option)
                                roleOpen = false
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Ilmanvirtauksen mittauskohta: suunta, muoto ja aukon mitat.
        if (channel.kind == ChannelKind.Velocity) {
            OutlinedButton(
                onClick = { ductOpen = !ductOpen },
                shape = RoundedCornerShape(6.dp),
            ) {
                Text(
                    when {
                        ductOpen -> "Sulje mittauskohta"
                        duct == null -> "Määritä mittauskohta"
                        else -> "Mittauskohta: ${duct.description}"
                    },
                )
            }
            if (ductOpen) {
                DuctEditor(
                    duct = duct ?: AirDuct(),
                    onChange = onDuctChange,
                )
            }
        }
    }
}

/** Ilmanvirtauksen mittauskohtan asetukset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DuctEditor(duct: AirDuct, onChange: (AirDuct) -> Unit) {
    var directionOpen by remember { mutableStateOf(false) }
    var shapeOpen by remember { mutableStateOf(false) }
    var diameter by remember { mutableStateOf(duct.diameterMm?.toString() ?: "") }
    var width by remember { mutableStateOf(duct.widthMm?.toString() ?: "") }
    var height by remember { mutableStateOf(duct.heightMm?.toString() ?: "") }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            "Ilman määrä lasketaan nopeudesta ja aukon poikkipinnasta: V̇ = v · A",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Suunta", style = MaterialTheme.typography.labelSmall)
                ExposedDropdownMenuBox(
                    expanded = directionOpen,
                    onExpandedChange = { directionOpen = it },
                ) {
                    OutlinedTextField(
                        value = duct.direction.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = directionOpen,
                        onDismissRequest = { directionOpen = false },
                    ) {
                        AirFlowDirection.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onChange(duct.copy(direction = option))
                                    directionOpen = false
                                },
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("Aukon muoto", style = MaterialTheme.typography.labelSmall)
                ExposedDropdownMenuBox(
                    expanded = shapeOpen,
                    onExpandedChange = { shapeOpen = it },
                ) {
                    OutlinedTextField(
                        value = duct.shape.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = shapeOpen,
                        onDismissRequest = { shapeOpen = false },
                    ) {
                        AirFlowShape.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onChange(duct.copy(shape = option))
                                    shapeOpen = false
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (duct.shape == AirFlowShape.Round) {
            OutlinedTextField(
                value = diameter,
                onValueChange = {
                    diameter = it
                    onChange(duct.copy(diameterMm = it.toDoubleOrNull()))
                },
                label = { Text("Halkaisija (mm)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = width,
                    onValueChange = {
                        width = it
                        onChange(duct.copy(widthMm = it.toDoubleOrNull()))
                    },
                    label = { Text("Leveys (mm)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = height,
                    onValueChange = {
                        height = it
                        onChange(duct.copy(heightMm = it.toDoubleOrNull()))
                    },
                    label = { Text("Korkeus (mm)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            duct.areaM2?.let { "Pinta-ala: ${formatNumber(it, 4)} m²" }
                ?: "Anna aukon mitat, jotta ilman määrä voidaan laskea",
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/** Sähkötehon lähde ja 1-vaiheen asetukset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ElectricalPanel(
    state: AppState,
    onElectricalSourceChange: (ElectricalSource) -> Unit,
    onManualElectricalChange: (Double?, Double?, Double?, Double?) -> Unit,
    onReferenceCopChange: (Double) -> Unit,
    onShellyHostChange: (String) -> Unit,
    onShellySubnetChange: (String) -> Unit,
    onScanShelly: () -> Unit,
    onSaveElectricalMeter: () -> Unit,
) {
    var sourceOpen by remember { mutableStateOf(false) }
    var manualPower by remember { mutableStateOf(state.manualPowerKw?.toString() ?: "") }
    var referenceCop by remember { mutableStateOf(formatNumber(state.referenceCop, 1)) }
    var shellyHost by remember(state.shellyHost) { mutableStateOf(state.shellyHost) }
    var shellySubnet by remember(state.shellySubnet) { mutableStateOf(state.shellySubnet) }

    PanelCard(title = "Sähköteho") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Lähde", style = MaterialTheme.typography.labelSmall)
                ExposedDropdownMenuBox(
                    expanded = sourceOpen,
                    onExpandedChange = { sourceOpen = it },
                ) {
                    OutlinedTextField(
                        value = state.electricalSource.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = sourceOpen,
                        onDismissRequest = { sourceOpen = false },
                    ) {
                        ElectricalSource.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onElectricalSourceChange(option)
                                    sourceOpen = false
                                },
                            )
                        }
                    }
                }
            }

            if (state.electricalSource == ElectricalSource.Manual) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Käsilukema (kW)", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = manualPower,
                        onValueChange = {
                            manualPower = it
                            onManualElectricalChange(
                                it.toDoubleOrNull(),
                                state.manualCurrentA,
                                state.manualVoltageV,
                                state.manualPowerFactor,
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (state.electricalSource == ElectricalSource.AirflowEstimate) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Vertailu-COP", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = referenceCop,
                        onValueChange = {
                            referenceCop = it
                            it.toDoubleOrNull()?.let(onReferenceCopChange)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Syöttövaihe tulee verkkokäyttöliittymästä. Mittausmenetelmä
        // riippuu vaiheesta ja mittarista: kolmevaiheisessa Teston
        // pihtiamperimittarissa mitataan yksi vaihe ja oletetaan tasapaino.
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WebPill(state.supplyPhase.label, tone = WebTone.Accent)
            Text(
                "Syöttövaihe bc-smartappista",
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextMuted,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            state.supplyPhase.methodLabel(state.electricalSource),
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        // Shelly-mittarin osoite ja lähiverkkohaku.
        if (state.electricalSource == ElectricalSource.Shelly) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Shellyn IP-osoite", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = shellyHost,
                        onValueChange = {
                            shellyHost = it
                            onShellyHostChange(it)
                        },
                        singleLine = true,
                        placeholder = { Text("192.168.50.120") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lähiverkko", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = shellySubnet,
                        onValueChange = {
                            shellySubnet = it
                            onShellySubnetChange(it)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onScanShelly,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Hae lähiverkosta")
                }
            }
            if (state.shellyScanStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    state.shellyScanStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
            if (state.shellyHosts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                state.shellyHosts.forEach { host ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                shellyHost = host
                                onShellyHostChange(host)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        WebDot(state.shellyHost == host, size = 8)
                        Text(host, style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
                    }
                }
            }
        }

        state.electricalMessage?.let { message ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
        }

        // Mittari tallennetaan mittausprojektiin, jotta verkkokäyttöliittymä
        // ja mittausasema näyttävät saman mittarin.
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = onSaveElectricalMeter,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = R1Colors.Primary,
                contentColor = Color.White,
            ),
        ) {
            Text("Tallenna mittari")
        }
    }
}

/** Kylmäaineen määrä: vaaka, lisäykset ja talteenotot. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChargePanel(
    state: AppState,
    onScaleWeightChange: (Double?) -> Unit,
    onScaleZeroChange: (Double?) -> Unit,
    onChargeChange: (ChargeAction, Double) -> Unit,
) {
    var weight by remember { mutableStateOf(state.scale.weightKg?.toString() ?: "") }
    var zero by remember { mutableStateOf(state.scale.zeroKg?.toString() ?: "") }
    var amount by remember { mutableStateOf("") }

    PanelCard(title = "Kylmäaine (vaaka)") {
        val onWeight: (String) -> Unit = {
            weight = it
            onScaleWeightChange(it.toDoubleOrNull())
        }
        val onZero: (String) -> Unit = {
            zero = it
            onScaleZeroChange(it.toDoubleOrNull())
        }
        val onAmount: (String) -> Unit = { amount = it }
        @Composable
        fun Field(m: Modifier, label: String, v: String, change: (String) -> Unit) {
            Column(modifier = m) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = v,
                    onValueChange = change,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (isCompactWidth()) {
            // Puhelimella kentät ovat allekkain, jotta ne eivät jää liian kapeiksi.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(Modifier.fillMaxWidth(), "Paino (kg)", weight, onWeight)
                Field(Modifier.fillMaxWidth(), "Nollapiste (kg)", zero, onZero)
                Field(Modifier.fillMaxWidth(), "Määrä (kg)", amount, onAmount)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(Modifier.weight(1f), "Paino (kg)", weight, onWeight)
                Field(Modifier.weight(1f), "Nollapiste (kg)", zero, onZero)
                Field(Modifier.weight(1f), "Määrä (kg)", amount, onAmount)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    amount.toDoubleOrNull()?.let { onChargeChange(ChargeAction.Added, it) }
                    amount = ""
                },
                shape = RoundedCornerShape(6.dp),
            ) {
                Text("Lisää kylmäainetta")
            }
            OutlinedButton(
                onClick = {
                    amount.toDoubleOrNull()?.let { onChargeChange(ChargeAction.Recovered, it) }
                    amount = ""
                },
                shape = RoundedCornerShape(6.dp),
            ) {
                Text("Ota talteen")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            buildString {
                append("Järjestelmässä: ")
                append(state.scale.netKg?.let { "${formatNumber(it, 2)} kg" } ?: "ei lukemaa")
                append("  ·  Lisätty: ${formatNumber(state.scale.addedKg, 2)} kg")
                append("  ·  Talteenotettu: ${formatNumber(state.scale.recoveredKg, 2)} kg")
            },
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSecondary,
        )

        if (state.scale.entries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            state.scale.entries.takeLast(5).forEach { entry ->
                Text(
                    "• ${entry.action.label} ${formatNumber(entry.kg, 2)} kg" +
                        (entry.note?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
            }
        }
    }
}

/**
 * Tyhjennys- ja tiiveyskoe-raportit.
 *
 * Molemmat raportit tallennetaan laitteelle ja voidaan jakaa PDF-muodossa.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportPanel(
    state: AppState,
    onKindChange: (ReportKind) -> Unit,
    onConfigChange: (ReportConfig) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onSave: () -> Unit,
    onDelete: (String) -> Unit,
    onExport: (ServiceReport) -> Unit,
) {
    val report = state.report

    // Syöttökentät ovat omassa tilassaan, jotta desimaalipilkku voidaan
    // kirjoittaa välillä (tila ei nollaa kenttää joka näppäyksellä).
    var targetText by remember { mutableStateOf(report.config.targetVacuumMbar.toString()) }
    var holdText by remember { mutableStateOf(report.config.holdSeconds.toString()) }
    var dropText by remember { mutableStateOf(report.config.maxDropBarPerHour.toString()) }
    var minDurationText by remember { mutableStateOf(report.config.minDurationSeconds.toString()) }

    PanelCard(title = "Raportit (tyhjennys / tiiveyskoe)") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReportKind.entries.forEach { kind ->
                val active = report.kind == kind
                if (active) {
                    Button(onClick = { onKindChange(kind) }, shape = RoundedCornerShape(6.dp)) {
                        Text(kind.label)
                    }
                } else {
                    OutlinedButton(
                        onClick = { onKindChange(kind) },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(kind.label)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Asiakas", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = report.config.customer.orEmpty(),
                    onValueChange = { onConfigChange(report.config.copy(customer = it)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Laite / kohde", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = report.config.device.orEmpty(),
                    onValueChange = { onConfigChange(report.config.copy(device = it)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Synkronoidut asiakkaat: vain ne, joille käyttäjä voi kirjoittaa.
        if (state.customers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            CustomerPicker(
                customers = state.customers,
                selected = report.config.customer,
                onSelect = { onConfigChange(report.config.copy(customer = it)) },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (report.kind == ReportKind.Evacuation) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tavoite (mbar abs)", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = {
                            targetText = it
                            it.toDoubleOrNull()?.let { value ->
                                onConfigChange(report.config.copy(targetVacuumMbar = value))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pidätysaika (s)", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = holdText,
                        onValueChange = {
                            holdText = it
                            it.toIntOrNull()?.let { value ->
                                onConfigChange(report.config.copy(holdSeconds = value))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sallittu pudotus (bar/h)", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = dropText,
                        onValueChange = {
                            dropText = it
                            it.toDoubleOrNull()?.let { value ->
                                onConfigChange(report.config.copy(maxDropBarPerHour = value))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Vähimmäiskesto (s)", style = MaterialTheme.typography.labelSmall)
                    OutlinedTextField(
                        value = minDurationText,
                        onValueChange = {
                            minDurationText = it
                            it.toIntOrNull()?.let { value ->
                                onConfigChange(report.config.copy(minDurationSeconds = value))
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = if (report.recording) onStop else onStart,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (report.recording) R1Colors.Danger else R1Colors.Primary,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(if (report.recording) "Pysäytä ja arvioi" else "Aloita mittaus")
            }
            OutlinedButton(
                onClick = onSave,
                shape = RoundedCornerShape(6.dp),
                enabled = report.points.size >= 2,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Tallenna raportti")
            }
            Text(
                "${report.points.size} pistettä",
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        if (report.points.size >= 2) {
            Spacer(modifier = Modifier.height(12.dp))
            PressureChart(points = report.points.map { it.pressureBarAbs ?: it.pressureBarG ?: 0.0 })
            Spacer(modifier = Modifier.height(8.dp))
            val last = report.points.last()
            Text(
                "Viimeisin: ${formatNumber((last.pressureBarAbs ?: 0.0) * 1000.0, 1)} mbar (abs)",
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        report.result?.let { result ->
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                result.verdict.label,
                style = MaterialTheme.typography.titleMedium,
                color = when (result.verdict) {
                    fi.remonttireitti.r1.report.Verdict.Pass -> R1Colors.Success
                    fi.remonttireitti.r1.report.Verdict.Fail -> R1Colors.Danger
                    fi.remonttireitti.r1.report.Verdict.Incomplete -> R1Colors.Warning
                },
            )
            Text(
                result.summary,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextSecondary,
            )
            result.metrics.forEach { metric ->
                Text(
                    "${metric.label}: ${formatNumber(metric.value, 2)} ${metric.unit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
            }
            result.notes.forEach { note ->
                Text(
                    "• $note",
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.Warning,
                )
            }
        }

        if (report.saved.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text("Tallennetut raportit", style = MaterialTheme.typography.titleSmall)
            report.saved.take(8).forEach { saved ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(saved.title, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${saved.kind.label} · ${saved.result.verdict.label} · " +
                                "${formatTimestamp(saved.startedAtMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.TextSubtle,
                        )
                    }
                    OutlinedButton(
                        onClick = { onExport(saved) },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text("PDF")
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = { onDelete(saved.id) },
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text("Poista")
                    }
                }
            }
        }
    }
}

/** Synkronoitujen asiakkaiden valitsin raporttia varten. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerPicker(
    customers: List<R1Customer>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf<String?>(null) + customers.map { it.name }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = selected ?: "Valitse asiakas",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Asiakas (synkattu)") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option ?: "Ei asiakasta") },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** Yksinkertainen painekäyrä. */
@Composable
private fun PressureChart(points: List<Double>) {
    val minP = points.minOrNull() ?: 0.0
    val maxP = points.maxOrNull() ?: 1.0
    val span = (maxP - minP).coerceAtLeast(0.0001)

    // Piirrosvärit nostetaan ennen canvasia: piirroslohko ei ole @Composable.
    val lineColor = R1Colors.Primary
    val markerColor = R1Colors.Danger

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(6.dp)),
    ) {
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = size.width * index / (points.size - 1).coerceAtLeast(1)
            val y = size.height * (1f - ((value - minP) / span).toFloat())
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
        val last = points.last()
        val y = size.height * (1f - ((last - minP) / span).toFloat())
        drawCircle(color = markerColor, radius = 5f, center = Offset(size.width, y))
    }
}

/** Laitteen ja kylmäaineen asetukset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("UNUSED_PARAMETER")
private fun ConfigPanel(
    state: AppState,
    onRefrigerantChange: (String) -> Unit,
    onSaveRefrigerant: () -> Unit,
) {
    var refrigerantExpanded by remember { mutableStateOf(false) }

    val refrigerants = listOf("R410A", "R32", "R290", "R134a", "R407C")
    // Projektin kylmäaine, syöttövaihe ja profiili tulevat webistä.
    // Paikallinen valinta on vain vara, kun projektia ei ole valittu.
    if (!state.projectId.isNullOrBlank()) return

    PanelCard(title = "Paikallinen vara-asetus") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Kylmäaine", style = MaterialTheme.typography.labelSmall)
                Spacer(modifier = Modifier.height(4.dp))
                ExposedDropdownMenuBox(
                    expanded = refrigerantExpanded,
                    onExpandedChange = { refrigerantExpanded = it },
                ) {
                    OutlinedTextField(
                        value = state.refrigerant,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = refrigerantExpanded)
                        },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = refrigerantExpanded,
                        onDismissRequest = { refrigerantExpanded = false },
                    ) {
                        refrigerants.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    onRefrigerantChange(option)
                                    refrigerantExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        WebHintText(
            "Tämä kylmäaine on vain paikallinen vara, kun mittausprojektia ei ole valittu. " +
                "Projektin kylmäaine tulee webistä. $WEB_EDIT_HINT.",
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
        )

        // Syöttövaihe tulee verkkokäyttöliittymästä, joten sitä vain luetaan.
        Spacer(modifier = Modifier.height(16.dp))
        Text("Syöttövaihe", style = MaterialTheme.typography.labelSmall)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WebPill(state.supplyPhase.label, tone = WebTone.Accent)
            Text(
                "Valitaan bc-smartappissa.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            state.supplyPhase.methodLabel(state.electricalSource),
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )
    }
}

/**
 * Yleinen paneeli kortti.
 *
 * Kortti on samaa tyyliä kuin verkkokäyttöliittymän kortit, jotta
 * tabletin sivut näyttävät yhtenäiseltä.
 *
 * @param title paneelin otsikko
 * @param modifier sijainti ja koko
 * @param content paneelin sisältö
 */
@Composable
fun PanelCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    WebCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(R1Colors.Primary),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = R1Colors.Text,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        content()
    }
}

/** Muotoilee luvun suomalaisella desimaalierottimella. */
fun formatNumber(value: Double, digits: Int): String {
    val rounded = String.format(java.util.Locale("fi", "FI"), "%.${digits}f", value)
    return rounded.replace(',', '.')
}

/** Muotoilee kellonajan. */
fun formatTime(instant: Instant): String =
    DateTimeFormatter.ofPattern("HH:mm:ss")
        .withZone(ZoneId.systemDefault())
        .format(instant)

/** Muotoilee aikaleiman. */
fun formatTimestamp(millis: Long): String =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))
