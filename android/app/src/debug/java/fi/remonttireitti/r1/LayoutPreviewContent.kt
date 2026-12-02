package fi.remonttireitti.r1

import androidx.compose.runtime.Composable
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.ui.AppState
import fi.remonttireitti.r1.ui.R1AppScreen
import fi.remonttireitti.r1.ui.theme.R1Theme
import java.time.Instant

/**
 * Debug-työkalu: R1AppScreen esimerkkitiedoilla ilman kirjautumista.
 * Käytössä sekä [LayoutPreviewActivity]ssä että kuvakaappaustestissä.
 */
@Composable
fun LayoutPreviewContent(recording: Boolean = false, dark: Boolean = false) {
    val sensors = SensorSnapshot(
        pLowBarG = 4.82,
        pHighBarG = 17.46,
        tSuctionC = 6.1,
        tDischargeC = 78.4,
        tLiquidC = 33.2,
        tExpansionOutC = 5.0,
        evapInC = 3.4,
        evapOutC = 0.6,
        condInC = 31.0,
        condOutC = 36.2,
        electricalPowerKw = 2.31,
    )
    val state = AppState(
        loading = false,
        loggedIn = true,
        userEmail = "esimerkki@bestcool.eu",
        projects = listOf(R1Project(id = "p1", name = "Maalämpöpumppu · Esimerkkitie 5")),
        projectId = "p1",
        testoConnected = true,
        testoStatusText = "Yhdistetty",
        powerConnected = true,
        cloudConnected = true,
        sensors = sensors,
        effectiveSensors = sensors,
        effectivePowerKw = 2.31,
        clockText = "13:51:07",
        shareStatusText = "Jakaa",
        recordingActive = recording,
        recordingStartedAt = if (recording) Instant.now().minusSeconds(754) else null,
    )
    R1Theme(dark = dark) {
            R1AppScreen(
                state = state,
                onLogin = { _, _ -> },
                onLogout = {},
                onStartMeasurement = {},
                onStopMeasurement = {},
                onSelectProject = {},
                onHeatingModeChange = {},
                onStartRecording = {},
                onStopRecording = {},
                onChannelRoleChange = { _, _ -> },
                onChannelSlotChange = { _, _ -> },
                onAirDuctChange = { _, _ -> },
                onRefrigerantChange = {},
                onSaveRefrigerant = {},
                onElectricalSourceChange = {},
                onShellyHostChange = {},
                onShellySubnetChange = {},
                onScanShelly = {},
                onSaveElectricalMeter = {},
                onManualElectricalChange = { _, _, _, _ -> },
                onManualSensorChange = { _, _ -> },
                onReferenceCopChange = {},
                onScaleWeightChange = {},
                onScaleZeroChange = {},
                onChargeChange = { _, _ -> },
                onTestoHostChange = {},
                onTestoScan = {},
                onTestoCandidateSelect = {},
                onThemeModeChange = {},
                onReportKindChange = {},
                onReportConfigChange = {},
                onStartReport = {},
                onStopReport = {},
                onSaveReport = {},
                onDeleteReport = {},
                onExportReport = {},
                onOpenUpdate = {},
                onCheckUpdate = {},
                onPressureSourceChange = {},
                onZeroEspPressure = {},
            )
    }
}
