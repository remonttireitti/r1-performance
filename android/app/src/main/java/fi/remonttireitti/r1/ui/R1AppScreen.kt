package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.measurement.AirDuct
import fi.remonttireitti.r1.measurement.AirFlowDirection
import fi.remonttireitti.r1.measurement.AirFlowShape
import fi.remonttireitti.r1.measurement.ChargeAction
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.ManualSensorKey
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
import fi.remonttireitti.r1.schematic.HydronicAnchored
import fi.remonttireitti.r1.report.ReportConfig
import fi.remonttireitti.r1.report.ReportKind
import fi.remonttireitti.r1.report.ServiceReport
import fi.remonttireitti.r1.data.R1Customer
import fi.remonttireitti.r1.data.R1ProjectDraft
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.MeasuredChannel
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tablet-sovelluksen päänäkymä.
 *
 * Rakenne on sama kuin R1 Mittari PC -sovelluksessa: yläreuna, välilehdet
 * (MITTAUS, ASETUKSET), mittausnäkymä (piirikaavio, laskentatulokset,
 * arvio ja trendi) sekä alapalkki.
 */
@Composable
fun R1AppScreen(
    state: AppState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onStartMeasurement: () -> Unit,
    onStopMeasurement: () -> Unit,
    onSelectProject: (String?) -> Unit,
    onHeatingModeChange: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
    onRefrigerantChange: (String) -> Unit,
    onDeviceTypeChange: (DeviceType) -> Unit,
    onSupplyPhaseChange: (SupplyPhase) -> Unit,
    onElectricalSourceChange: (ElectricalSource) -> Unit,
    onManualElectricalChange: (Double?, Double?, Double?, Double?) -> Unit,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
    onCreateProject: (R1ProjectDraft) -> Unit,
    onReferenceCopChange: (Double) -> Unit,
    onScaleWeightChange: (Double?) -> Unit,
    onScaleZeroChange: (Double?) -> Unit,
    onChargeChange: (ChargeAction, Double) -> Unit,
    onTestoHostChange: (String?) -> Unit,
    onReportKindChange: (ReportKind) -> Unit,
    onReportConfigChange: (ReportConfig) -> Unit,
    onStartReport: () -> Unit,
    onStopReport: () -> Unit,
    onSaveReport: () -> Unit,
    onDeleteReport: (String) -> Unit,
    onExportReport: (ServiceReport) -> Unit,
) {
    // Kirjautuminen ei estä mittausta: ilman tunnuksia anturit, piirikaavio
    // ja analyysi toimivat paikallisesti, mutta pilvisyötti on pois. Sama
    // periaate kuin legacy-versiossa.
    var tab by rememberSaveable { mutableStateOf(AppTab.Measurement) }
    var settingsTab by rememberSaveable { mutableStateOf(SettingsTab.Connections) }
    // Kaaviosivun oletusnäkymä on kylmäainepiiri: se on selkein ja täyttää
    // sivun leveydeltään myös pystytyssä tabletissa.
    var schematicScope by rememberSaveable { mutableStateOf(SchematicScope.Refrigerant) }
    // Yläreunan rivi ja alapalkki voidaan piilottaa, jotta kaavio saa
    // enemmän tilaa.
    var headerExpanded by rememberSaveable { mutableStateOf(true) }
    var statusExpanded by rememberSaveable { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize().background(R1Colors.BgPage)) {
        PcHeader(
            state = state,
            onSelectProject = onSelectProject,
            onToggleRecording = { if (state.recordingActive) onStopRecording() else onStartRecording() },
            onHeatingModeChange = onHeatingModeChange,
            expanded = headerExpanded,
            onToggleExpanded = { headerExpanded = !headerExpanded },
            statusExpanded = statusExpanded,
            onToggleStatus = { statusExpanded = !statusExpanded },
        )
        PcTabStrip(selected = tab, onSelect = { tab = it })

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                // Kaavio täyttää koko sivun, joten sitä ei vieritetä.
                AppTab.Schematic -> SchematicView(
                    state = state,
                    scope = schematicScope,
                    onScopeChange = { schematicScope = it },
                    onManualSensorChange = onManualSensorChange,
                    onManualElectricalChange = onManualElectricalChange,
                )
                AppTab.Measurement -> ScrollablePage {
                    // Kirjautuminen ei estä mittausta: ilman tunnuksia
                    // anturit, piirikaavio ja analyysi toimivat paikallisesti
                    // ja pilvisyötti on pois. Sama periaate kuin
                    // legacy-versiossa.
                    if (!state.loggedIn) {
                        var loginOpen by rememberSaveable { mutableStateOf(false) }
                        if (loginOpen) {
                            LoginCard(
                                state = state,
                                onLogin = onLogin,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        } else {
                            PanelCard(title = "PILVISYÖTTI POIS") {
                                Text(
                                    "Mittaus, piirikaavio ja analyysi toimivat ilman " +
                                        "kirjautumista. Kirjautumalla mittaukset tallentuvat " +
                                        "bc-smartappiin ja näkyvät huoltohistoriassa.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = R1Colors.TextMuted,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(onClick = { loginOpen = true }) {
                                    Text("Kirjaudu bc-smartappiin")
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }
                    MeasurementView(
                        state = state,
                        onStart = onStartMeasurement,
                        onStop = onStopMeasurement,
                        onHeatingModeChange = onHeatingModeChange,
                        onStartRecording = onStartRecording,
                        onStopRecording = onStopRecording,
                        onManualSensorChange = onManualSensorChange,
                        onCreateProject = onCreateProject,
                    )
                }
                AppTab.Results -> ScrollablePage {
                    ResultsPanel(state = state)
                }
                AppTab.Trend -> ScrollablePage {
                    TrendCombinedChartCard(history = state.history)
                }
                AppTab.Diagnostics -> ScrollablePage {
                    DiagnosticsView(state = state)
                }
                AppTab.Settings -> ScrollablePage {
                    SettingsTabStrip(selected = settingsTab, onSelect = { settingsTab = it })
                    when (settingsTab) {
                        SettingsTab.Connections -> ConnectionPanel(
                            state = state,
                            onTestoHostChange = onTestoHostChange,
                        )
                        SettingsTab.Sensors -> ProbePanel(
                            state = state,
                            onChannelRoleChange = onChannelRoleChange,
                            onAirDuctChange = onAirDuctChange,
                        )
                        SettingsTab.Measurement -> {
                            ConfigPanel(
                                state = state,
                                onRefrigerantChange = onRefrigerantChange,
                                onDeviceTypeChange = onDeviceTypeChange,
                                onSupplyPhaseChange = onSupplyPhaseChange,
                            )
                            ElectricalPanel(
                                state = state,
                                onElectricalSourceChange = onElectricalSourceChange,
                                onManualElectricalChange = onManualElectricalChange,
                                onReferenceCopChange = onReferenceCopChange,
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
                            // Kirjautuminen on vapaaehtoinen, mutta se löytyy
                            // myös asetuksista.
                            if (!state.loggedIn) {
                                LoginCard(
                                    state = state,
                                    onLogin = onLogin,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            DeviceInfoCard(state = state, onSwitchUser = onLogout)
                        }
                    }
                }
            }
        }

        if (statusExpanded) {
            PcStatusBar(state = state)
        }
    }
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/**
 * Mittausnäkymä.
 *
 * Vain mittaus: anturien lukemat, mittausnapit, projekti ja käsinsyöttö.
 * Kaavio, laskentatulokset ja arvio ovat omilla sivuillaan, jotta kukin näkyy
 * selvästi omassa ruudussaan.
 *
 * @param state sovelluksen tila
 * @param onStart mittauksen aloitus
 * @param onStop mittauksen lopetus
 */
@Composable
private fun MeasurementView(
    state: AppState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onHeatingModeChange: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
    onCreateProject: (R1ProjectDraft) -> Unit,
) {
    LiveReadingsCard(state = state)

    MeasurementActions(state = state, onStart = onStart, onStop = onStop)

    ProjectPanel(
        state = state,
        onHeatingModeChange = onHeatingModeChange,
        onStartRecording = onStartRecording,
        onStopRecording = onStopRecording,
        onCreateProject = onCreateProject,
    )

    // Puuttuvat mittauspisteet täydennetään käsin.
    ManualSensorPanel(state = state, onManualSensorChange = onManualSensorChange)
}

/**
 * Anturien lukemat mittausnäkymässä.
 *
 * Kaikki mitatut arvot näkyvät pelkillä riveillä, jotta mittauksen tila on
 * nähtävissä ilman kaaviota.
 *
 * @param state sovelluksen tila
 */
@Composable
private fun LiveReadingsCard(state: AppState) {
    val sensors = state.effectiveSensors
    val rows = listOf(
        "Imupaine" to (sensors.pLowBarG?.let { "${fiNumber(it, 2)} bar" } ?: "—"),
        "Korkeapaine" to (sensors.pHighBarG?.let { "${fiNumber(it, 2)} bar" } ?: "—"),
        "Imuputki" to (sensors.tSuctionC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "Kuumakaasu" to (sensors.tDischargeC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "Nestelinja" to (sensors.tLiquidC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "TXV jälkeen" to (sensors.tExpansionOutC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "Höyrystin kenno" to (sensors.evapCoilC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "Lauhdutin kenno" to (sensors.condCoilC?.let { "${fiNumber(it, 1)} °C" } ?: "—"),
        "Sähköteho" to (state.effectivePowerKw?.let { "${fiNumber(it, 2)} kW" } ?: "—"),
        "Virta" to (sensors.electricalCurrentA?.let { "${fiNumber(it, 1)} A" } ?: "—"),
        "Jännite" to (sensors.electricalVoltageV?.let { "${fiNumber(it, 0)} V" } ?: "—"),
        "Tehotoimijatekijä" to (sensors.electricalPowerFactor?.let { fiNumber(it, 2) } ?: "—"),
    )
    PanelCard(title = "MITATUT ARVOT") {
        val half = (rows.size + 1) / 2
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                rows.take(half).forEach { (label, value) -> ReadingRow(label, value) }
            }
            Column(modifier = Modifier.weight(1f)) {
                rows.drop(half).forEach { (label, value) -> ReadingRow(label, value) }
            }
        }
    }
}

/**
 * Yksi lukemaparit mittausnäkymässä.
 *
 * @param label mittauksen nimi
 * @param value mitattu arvo
 */
@Composable
private fun ReadingRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
            fontFamily = FontFamily.Monospace,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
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
    DiagnosticsPanel(assessments = state.assessments)
}

/**
 * Piirikaavio omana sivuna.
 *
 * Kaavio täyttää koko sivun ja sitä voi käyttää kosketuksella: anturin
 * painallus avaa käsinsyötön. Yläreunassa valitaan näytettävä piiri, ja
 * zoomausnäppäimillä kaavio saa suurennettua.
 *
 * @param state sovelluksen tila
 * @param scope valittu piiri
 * @param onScopeChange piirin vaihto
 * @param onManualSensorChange käsinarvon asetus
 * @param onManualElectricalChange sähkötehon käsinsyöttö
 */
@Composable
private fun SchematicView(
    state: AppState,
    scope: SchematicScope,
    onScopeChange: (SchematicScope) -> Unit,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
    onManualElectricalChange: (Double?, Double?, Double?, Double?) -> Unit,
) {
    var manualKey by remember { mutableStateOf<ManualSensorKey?>(null) }
    var manualPowerDialog by remember { mutableStateOf(false) }

    // Tabletilla näyttö voi olla pystyssä. Silloin piirros täyttää sivun
    // leveyden ja sivua vieritetään, vaakassa näkymä mahtuu kokonaan näytölle.
    val configuration = LocalConfiguration.current
    val portrait = configuration.screenHeightDp > configuration.screenWidthDp

    // Näytettävät piirit riippuvat laitetyypistä: maalämpöpumpulla on sekä
    // lämmitys- että keruupiiri, ilmalämpöpumpulla vain lämmityspiiri.
    val equipment = state.projects.firstOrNull { it.id == state.projectId }?.equipmentType
    val policy = HydronicAnchored.policy(equipment)
    val scopes = buildList {
        add(SchematicScope.Refrigerant)
        if (policy.first) add(SchematicScope.Heating)
        if (policy.second) add(SchematicScope.Collection)
        add(SchematicScope.All)
    }
    // Jos valittu piiri ei ole käytettävissä, näytetään koko laite.
    val shown = if (scope in scopes) scope else SchematicScope.All

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(if (portrait) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SchematicScopeStrip(selected = shown, scopes = scopes, onSelect = onScopeChange)
        // Kerrotaan, miksi arvot ovat tyhjät: ilman Testo Smart -sovellusta
        // antureita ei lueta lainkaan.
        if (!state.testoConnected) {
            PanelCard(title = "ANTURIARVOT EIVÄT KULJE") {
                Text(
                    "Testo Smart ei ole yhteydessä. Avaa Testo Smart -sovellus " +
                        "tabletilla (tai puhelimella samassa lähiverkossa) ja pidä se " +
                        "etualanalla koko mittauksen ajan. Arvot tulevat kaavioon heti.",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
        }
        SchematicPanel(
            state = state,
            modifier = if (portrait) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            scope = shown,
            fill = true,
            portrait = portrait,
            onProbeTap = { manualKey = it },
            onElectricalTap = { manualPowerDialog = true },
        )
    }

    if (manualKey != null) {
        val key = manualKey ?: return
        ManualValueDialog(
            key = key,
            current = key.read(state.manualSensors),
            onDismiss = { manualKey = null },
            onConfirm = { value ->
                onManualSensorChange(key, value)
                manualKey = null
            },
        )
    }

    if (manualPowerDialog) {
        ElectricalManualDialog(
            powerKw = state.manualPowerKw,
            currentA = state.manualCurrentA,
            voltageV = state.manualVoltageV,
            powerFactor = state.manualPowerFactor,
            defaultVoltage = state.defaultVoltage,
            onDismiss = { manualPowerDialog = false },
            onConfirm = { power, current, voltage, factor ->
                onManualElectricalChange(power, current, voltage, factor)
                manualPowerDialog = false
            },
        )
    }
}

/**
 * Käsinsyöttö yhdelle mittauspisteelle.
 *
 * Avautuu, kun kaavion anturitunnistetta painetaan. Anturin arvo on aina
 * ensisijainen: käsinarvo täydentää vain sitä, mitä anturi ei mittaa.
 *
 * @param key mittauspiste
 * @param current nykyinen käsinarvo
 * @param onDismiss sulkeminen
 * @param onConfirm arvon tallennus (null = tyhjennetään)
 */
@Composable
private fun ManualValueDialog(
    key: ManualSensorKey,
    current: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double?) -> Unit,
) {
    var text by remember(key) { mutableStateOf(current?.let { it.toString() } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Käsinsyöttö: ${key.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Anturilta ei tule lukemaa. Syötä arvo käsin (${key.unit}). " +
                        "Käsinarvo koskee vain tätä analyysiä: sitä ei lähetetä pilveen.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(key.unit) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text.trim().replace(',', '.').toDoubleOrNull()) }) {
                Text("TALLENNA")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onConfirm(null) }) { Text("TYHJENNÄ") }
                TextButton(onClick = onDismiss) { Text("PERUUTA") }
            }
        },
    )
}

/**
 * Sähköarvojen käsinsyöttö.
 *
 * Avautuu, kun kaavion SÄHKÖ-laatikkoa painetaan ja tehoa ei ole mitattu.
 * Sama kuin web-käyttöliittymässä: tehon voi antaa suoraan (kW) tai antaa
 * virran, jännitteen ja tehokerroin, jolloin teho arvioidaan:
 * P = U · I · cos φ. Käsinarvot koskevat vain tätä analyysiä: niitä ei
 * lähetetä pilveen.
 *
 * @param powerKw nykyinen käsilukema (kW)
 * @param currentA nykyinen käsilukema (A)
 * @param voltageV nykyinen käsilukema (V)
 * @param powerFactor nykyinen käsilukema (cos φ)
 * @param defaultVoltage vaiheen oletusjännite (V)
 * @param onDismiss sulkeminen
 * @param onConfirm arvojen tallennus (null = tyhjennetään)
 */
@Composable
private fun ElectricalManualDialog(
    powerKw: Double?,
    currentA: Double?,
    voltageV: Double?,
    powerFactor: Double?,
    defaultVoltage: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double?, Double?, Double?, Double?) -> Unit,
) {
    var powerText by remember { mutableStateOf(powerKw?.let { fiNumber(it, 2) } ?: "") }
    var currentText by remember { mutableStateOf(currentA?.let { fiNumber(it, 1) } ?: "") }
    var voltageText by remember {
        mutableStateOf(voltageV?.let { fiNumber(it, 0) } ?: fiNumber(defaultVoltage, 0))
    }
    var factorText by remember {
        mutableStateOf(powerFactor?.let { fiNumber(it, 2) } ?: fiNumber(R1_POWER_FACTOR_DEFAULT, 2))
    }

    val parsedPower = powerText.trim().replace(',', '.').toDoubleOrNull()
    val parsedCurrent = currentText.trim().replace(',', '.').toDoubleOrNull()
    val parsedVoltage = voltageText.trim().replace(',', '.').toDoubleOrNull()
    val parsedFactor = factorText.trim().replace(',', '.').toDoubleOrNull()
    // Teho joko annetaan suoraan tai arvioidaan ampeereista. Kolmivaiheessa
    // kerroin riippuu jännitteen laadusta: pääjännite (400 V) → √3,
    // vaihejännite (230 V) → 3 tasapainoista vaihetta.
    val effectiveVoltage = parsedVoltage ?: defaultVoltage
    val lineVoltage = effectiveVoltage >= R1_VOLTAGE_THREE_PHASE - 50.0
    val threePhase = lineVoltage || defaultVoltage >= R1_VOLTAGE_THREE_PHASE - 50.0
    val multiplier = when {
        !threePhase -> 1.0
        lineVoltage -> R1_THREE_PHASE_FACTOR
        else -> R1_PHASE_COUNT
    }
    val estimatedKw = parsedPower ?: if (parsedCurrent != null && parsedCurrent > 0.0) {
        multiplier * effectiveVoltage * parsedCurrent *
            (parsedFactor ?: R1_POWER_FACTOR_DEFAULT) / 1000.0
    } else {
        null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Käsinsyöttö: sähköarvot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Sähkömittarilta ei tule lukemaa. Syötä sähköteho käsin (kW) " +
                        "tai anna virta, jännite ja tehokerroin: teho lasketaan " +
                        "1 vaihe: P = U × I × cos φ. 3 vaihe: pääjännite " +
                        "(400 V): P = √3 × U × I × cos φ, vaihejännite (230 V): " +
                        "P = 3 × U × I × cos φ. Oletustehokerroin on " +
                        "${fiNumber(R1_POWER_FACTOR_DEFAULT, 2)} (kompressorin " +
                        "tyypillinen arvo). Käsinarvot koskevat vain tätä " +
                        "analyysiä: niitä ei lähetetä pilveen.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = powerText,
                    onValueChange = { powerText = it },
                    label = { Text("Sähköteho (kW)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = currentText,
                    onValueChange = { currentText = it },
                    label = { Text("Virta (A)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = voltageText,
                    onValueChange = { voltageText = it },
                    label = { Text("Jännite (V)") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = factorText,
                    onValueChange = { factorText = it },
                    label = { Text("Tehokerroin (cos φ)") },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { voltageText = fiNumber(R1_VOLTAGE_SINGLE_PHASE, 0) }) {
                        Text("1 vaihe · 230 V")
                    }
                    TextButton(onClick = { voltageText = fiNumber(R1_VOLTAGE_THREE_PHASE, 0) }) {
                        Text("3 vaihe · 400 V")
                    }
                }
                estimatedKw?.let {
                    Text(
                        "Sähköteho: ${fiNumber(it, 2)} kW" +
                            if (parsedPower == null) {
                                " (arvioitu ampeereista: " +
                                    when {
                                        !threePhase -> ""
                                        lineVoltage -> "√3 × "
                                        else -> "${fiNumber(R1_PHASE_COUNT, 0)} × "
                                    } +
                                    "${fiNumber(effectiveVoltage, 0)} V × " +
                                    "${fiNumber(parsedCurrent ?: 0.0, 1)} A × cos φ " +
                                    "${fiNumber(parsedFactor ?: R1_POWER_FACTOR_DEFAULT, 2)}" +
                                    ")"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextSecondary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        parsedPower,
                        parsedCurrent,
                        parsedVoltage,
                        parsedFactor,
                    )
                },
            ) {
                Text("TALLENNA")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onConfirm(null, null, null, null) }) { Text("TYHJENNÄ") }
                TextButton(onClick = onDismiss) { Text("PERUUTA") }
            }
        },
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
    PanelCard(title = "Mittaus") {
        val project = state.projects.firstOrNull { it.id == state.projectId }
        val missing = project?.let {
            ProjectRequirements.missing(it, state.channelRoles, state.sensors)
        } ?: emptyList()
        val blocked = !state.measuring && project != null && missing.isNotEmpty()

        if (blocked) {
            Text(
                "Tallennusta ei aloiteta, ennen kuin projektin anturit ovat paikallaan. " +
                    "Puuttuu: ${missing.joinToString(", ") { it.label }}.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (state.measuring && !state.hasSensorData) {
            Text(
                "Ei anturidataa - Testo Smart -yhteyttä ei ole. Mittaus käynnissä, " +
                    "mutta arvot eivät päivity.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = if (state.measuring) onStop else onStart,
                enabled = !blocked,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (state.measuring) R1Colors.Danger else R1Colors.Primary,
                ),
                modifier = Modifier.height(42.dp),
            ) {
                Text(if (state.measuring) "Pysäytä mittaus" else "Aloita mittaus")
            }

            state.cop?.warnings?.takeIf { it.isNotEmpty() }?.let { warnings ->
                Column(modifier = Modifier.weight(1f)) {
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
}


/**
 * Laitteen tunnukset ja käyttäjähallinta.
 *
 * Oletukseltaan tiivistetty: laitteen nimi, kirjautunut käyttäjä ja
 * yhteyden tila ovat näkyvissä, laitteen tunnus avataan tarvittaessa.
 *
 * @param state sovelluksen tila
 * @param onSwitchUser vaihda käyttäjä (poistaa vain kirjautumistiedot)
 */
@Composable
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
            state.deviceError?.let { deviceError ->
                Text(
                    deviceError,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.Danger,
                )
            }
            // Sydämentyksen virhe: laite ei tavoita pilveä.
            state.heartbeatError?.let { heartbeatError ->
                Text(
                    heartbeatError,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.Danger,
                )
            }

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

/** Yhteyksien ja synkin tilan paneeli. */
@Composable
private fun ConnectionPanel(
    state: AppState,
    onTestoHostChange: (String?) -> Unit,
) {
    PanelCard(title = "Yhteydet") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ConnectionTile(
                title = "Testo Smart",
                value = state.testoStatusText,
                detail = state.testoHost?.let { host ->
                    if (state.testoProbes.isEmpty()) {
                        host
                    } else {
                        "$host · ${state.testoProbes.size} anturia"
                    }
                } ?: "Odottaa yhteyttä",
                ok = state.testoConnected,
                modifier = Modifier.weight(1f),
            )
            ConnectionTile(
                title = "Sähkömittaus (ESP32)",
                value = if (state.powerConnected) "Yhdetetty" else "Ei yhteyttä",
                detail = if (state.powerConnected) {
                    "PZEM-004T · UDP"
                } else {
                    "Odottaa mittasalkkua"
                },
                ok = state.powerConnected,
                modifier = Modifier.weight(1f),
            )
            ConnectionTile(
                title = "Synkki bc-smartappiin",
                value = if (state.cloudConnected) "Yhdistetty" else "Ei yhteyttä",
                detail = buildString {
                    val heartbeat = state.lastHeartbeatAt
                    val sync = state.lastSyncAt
                    when {
                        heartbeat != null && sync != null ->
                            append("Yhteys ${formatTime(heartbeat)} · mittaus ${formatTime(sync)}")
                        heartbeat != null -> append("Yhteys ${formatTime(heartbeat)}")
                        sync != null -> append("Mittaus ${formatTime(sync)}")
                        else -> append("Odottaa yhteyttä")
                    }
                },
                ok = state.cloudConnected,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.pendingUpload > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Jonossa ${state.pendingUpload} näytettä - ne säilyvät laitteella ja " +
                    "lähetetään, kun yhteys palvelimeen palautuu.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
        }
        if (state.syncError != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                state.syncError,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Danger,
            )
        } else if (state.uploadHint != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                state.uploadHint,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        TestoSourceBlock(state = state, onTestoHostChange = onTestoHostChange)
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

        state.testoError?.let { error ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
        }
    }
}

/** Yhteystilenetti. */
@Composable
private fun ConnectionTile(
    title: String,
    value: String,
    detail: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgMuted),
        border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier,
    ) {
        Row(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (ok) R1Colors.Success else R1Colors.BorderStrong),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(value, style = MaterialTheme.typography.titleMedium)
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextSubtle,
                )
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
 * Rivit ovat oletukseltaan kompakteja: roolivalitsin ja ilmanvirtauksen
 * mittauskohta näkyvät vain avatussa rivissä, ja vain yksi rivi kerrallaan
 * saa olla auki.
 */
@Composable
private fun ProbePanel(
    state: AppState,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
) {
    // Vain yksi rivi kerrallaan auki - muuten mittausnäkymä täyttyy.
    var openKey by remember { mutableStateOf<String?>(null) }

    PanelCard(title = "Anturit") {
        Text(
            "Avaa rivi (▼), niin saat valita roolin ja määrittää ilmanvirtauksen mittauskohtan.",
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
                    role = state.channelRoles[key],
                    duct = state.airDucts[key],
                    quality = state.channelQuality[key],
                    expanded = openKey == key,
                    onToggle = { openKey = if (openKey == key) null else key },
                    onRoleChange = { onChannelRoleChange(key, it) },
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
    duct: AirDuct?,
    quality: SensorLinkStatus? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRoleChange: (ProbeRole) -> Unit,
    onDuctChange: (AirDuct) -> Unit,
) {
    var ductOpen by remember { mutableStateOf(false) }
    var roleOpen by remember { mutableStateOf(false) }

    // Roolit rajataan kanavan tyypin mukaan.
    val options = ProbeRole.entries.filter { it == ProbeRole.None || it.kind == channel.kind }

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
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        channel.format(2),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        color = R1Colors.TextSecondary,
                    )
                }
                Text(
                    if (role != null && role != ProbeRole.None) {
                        "Rooli: ${role.label}"
                    } else {
                        "Rooli: ei valittu"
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
                    .width(280.dp)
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
                modifier = Modifier.width(220.dp),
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
                    modifier = Modifier.width(180.dp),
                )
                OutlinedTextField(
                    value = height,
                    onValueChange = {
                        height = it
                        onChange(duct.copy(heightMm = it.toDoubleOrNull()))
                    },
                    label = { Text("Korkeus (mm)") },
                    singleLine = true,
                    modifier = Modifier.width(180.dp),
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
) {
    var sourceOpen by remember { mutableStateOf(false) }
    var manualPower by remember { mutableStateOf(state.manualPowerKw?.toString() ?: "") }
    var referenceCop by remember { mutableStateOf(formatNumber(state.referenceCop, 1)) }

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

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            when (state.electricalSource) {
                ElectricalSource.Esp32 ->
                    "1-vaiheessa mittasalkun vaiheen 1 pätöteho, 3-vaiheessa kolmen vaiheen summa."
                ElectricalSource.Testo -> if (state.supplyPhase.usesThreeMeters) {
                    "Testo mittaa yhden vaiheen: kokonaisteho arvioidaan 3 × vaiheen teho " +
                        "(vaiheet oletetaan tasapainossa, poikkeama enintään 5 %)."
                } else {
                    "Testo mittaa koneen vaiheen: 1-vaiheessa mitattu pätöteho on koko koneen teho."
                }
                ElectricalSource.Manual -> "Syötä laitteen pätöteho käsin (kW)."
                ElectricalSource.AirflowEstimate ->
                    "Sähköteho arvioidaan ilmanvirtauksesta: P = Q / vertailu-COP."
            },
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )
    }
}

/** Kylmäaineen määrä: vaaka, lisäykset ja talteenotot. */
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Paino (kg)", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = weight,
                    onValueChange = {
                        weight = it
                        onScaleWeightChange(it.toDoubleOrNull())
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Nollapiste (kg)", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = zero,
                    onValueChange = {
                        zero = it
                        onScaleZeroChange(it.toDoubleOrNull())
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Määrä (kg)", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = if (report.recording) onStop else onStart,
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (report.recording) R1Colors.Danger else R1Colors.Primary,
                ),
            ) {
                Text(if (report.recording) "Pysäytä ja arvioi" else "Aloita mittaus")
            }
            OutlinedButton(
                onClick = onSave,
                shape = RoundedCornerShape(6.dp),
                enabled = report.points.size >= 2,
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
        drawPath(path, color = R1Colors.Primary, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f))
        val last = points.last()
        val y = size.height * (1f - ((last - minP) / span).toFloat())
        drawCircle(color = R1Colors.Danger, radius = 5f, center = Offset(size.width, y))
    }
}

/** Laitteen ja kylmäaineen asetukset. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigPanel(
    state: AppState,
    onRefrigerantChange: (String) -> Unit,
    onDeviceTypeChange: (DeviceType) -> Unit,
    onSupplyPhaseChange: (SupplyPhase) -> Unit,
) {
    var refrigerantExpanded by remember { mutableStateOf(false) }
    var deviceTypeExpanded by remember { mutableStateOf(false) }
    var supplyExpanded by remember { mutableStateOf(false) }
    var refrigerant by remember { mutableStateOf(state.refrigerant) }

    val refrigerants = listOf("R410A", "R32", "R290", "R134a", "R407C")

    PanelCard(title = "Asetukset") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Kylmäaine", style = MaterialTheme.typography.labelSmall)
                Spacer(modifier = Modifier.height(4.dp))
                ExposedDropdownMenuBox(
                    expanded = refrigerantExpanded,
                    onExpandedChange = { refrigerantExpanded = it },
                ) {
                    OutlinedTextField(
                        value = refrigerant,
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
                                    refrigerant = option
                                    onRefrigerantChange(option)
                                    refrigerantExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("Laitetyyppi", style = MaterialTheme.typography.labelSmall)
                Spacer(modifier = Modifier.height(4.dp))
                ExposedDropdownMenuBox(
                    expanded = deviceTypeExpanded,
                    onExpandedChange = { deviceTypeExpanded = it },
                ) {
                    OutlinedTextField(
                        value = state.deviceType.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = deviceTypeExpanded)
                        },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = deviceTypeExpanded,
                        onDismissRequest = { deviceTypeExpanded = false },
                    ) {
                        DeviceType.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onDeviceTypeChange(option)
                                    deviceTypeExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text("Kompressorin syöttö", style = MaterialTheme.typography.labelSmall)
                Spacer(modifier = Modifier.height(4.dp))
                ExposedDropdownMenuBox(
                    expanded = supplyExpanded,
                onExpandedChange = { supplyExpanded = it },
                ) {
                    OutlinedTextField(
                        value = state.supplyPhase.label,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = supplyExpanded)
                        },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = supplyExpanded,
                        onDismissRequest = { supplyExpanded = false },
                    ) {
                        SupplyPhase.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onSupplyPhaseChange(option)
                                    supplyExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Yleinen paneeli kortti. */
@Composable
fun PanelCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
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
