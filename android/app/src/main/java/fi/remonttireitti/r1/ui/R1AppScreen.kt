package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.SensorLinkStatus
import fi.remonttireitti.r1.measurement.SensorStability
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.report.ReportConfig
import fi.remonttireitti.r1.report.ReportKind
import fi.remonttireitti.r1.report.ServiceReport
import fi.remonttireitti.r1.data.R1Customer
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.MeasuredChannel
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Sovelluksen näkymät (sivupalkin valikot). */
enum class AppTab(val label: String) {
    /** Mittaus: COP, tehot, kylmäaine ja varoitukset. */
    Measurement("Mittaus"),

    /** Anturit: kanavat, roolit ja ilmanvirtauksen mittauskohta. */
    Sensors("Anturit"),

    /** Kylmäaine: vaaka, lisäykset ja talteenotot. */
    Charge("Kylmäaine"),

    /** Raportit: tyhjennys ja tiiveyskoe. */
    Reports("Raportit"),

    /** Yhteydet: Testo Smart, mittasalkku ja synkki. */
    Connections("Yhteydet"),

    /** Asetukset: kylmäaine, laitetyyppi ja syöttö. */
    Settings("Asetukset"),
}

/**
 * Tablet-sovelluksen päänäkymä.
 *
 * Rakenne jäljittelee bc-smartappin verkko-UI:tä: vasemmalla navigointi,
 * oikealla sisältö paneeleina. Jokainen osa-alue on omassa näkymässään, jotta
 * mittausnäkymä pysyy siistinä eikä anturilukemat heilu koko ajan.
 */
@Composable
fun R1AppScreen(
    state: AppState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onStartMeasurement: () -> Unit,
    onStopMeasurement: () -> Unit,
    onChannelRoleChange: (String, ProbeRole) -> Unit,
    onAirDuctChange: (String, AirDuct) -> Unit,
    onRefrigerantChange: (String) -> Unit,
    onDeviceTypeChange: (DeviceType) -> Unit,
    onSupplyPhaseChange: (SupplyPhase) -> Unit,
    onElectricalSourceChange: (ElectricalSource) -> Unit,
    onManualPowerChange: (Double?) -> Unit,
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
    if (!state.loggedIn) {
        LoginScreen(state = state, onLogin = onLogin)
        return
    }

    var tab by remember { mutableStateOf(AppTab.Measurement) }

    Row(modifier = Modifier.fillMaxSize().background(R1Colors.BgPage)) {
        Sidebar(state = state, tab = tab, onTabChange = { tab = it }, onLogout = onLogout)
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            TopBar(state = state, tab = tab)
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (tab) {
                    AppTab.Measurement -> {
                        MeasurementPanel(
                            state = state,
                            onStart = onStartMeasurement,
                            onStop = onStopMeasurement,
                        )
                        // Käyrä heti mittaripaneelin alle - sama näkymä kuin
                        // bc-smartappin verkko-UI:ssa (mittarit + kaavio).
                        TrendChartCard(history = state.history)
                    }
                    AppTab.Sensors -> ProbePanel(
                        state = state,
                        onChannelRoleChange = onChannelRoleChange,
                        onAirDuctChange = onAirDuctChange,
                    )
                    AppTab.Charge -> ChargePanel(
                        state = state,
                        onScaleWeightChange = onScaleWeightChange,
                        onScaleZeroChange = onScaleZeroChange,
                        onChargeChange = onChargeChange,
                    )
                    AppTab.Reports -> ReportPanel(
                        state = state,
                        onKindChange = onReportKindChange,
                        onConfigChange = onReportConfigChange,
                        onStart = onStartReport,
                        onStop = onStopReport,
                        onSave = onSaveReport,
                        onDelete = onDeleteReport,
                        onExport = onExportReport,
                    )
                    AppTab.Connections -> ConnectionPanel(
                        state = state,
                        onTestoHostChange = onTestoHostChange,
                    )
                    AppTab.Settings -> {
                        ConfigPanel(
                            state = state,
                            onRefrigerantChange = onRefrigerantChange,
                            onDeviceTypeChange = onDeviceTypeChange,
                            onSupplyPhaseChange = onSupplyPhaseChange,
                        )
                        ElectricalPanel(
                            state = state,
                            onElectricalSourceChange = onElectricalSourceChange,
                            onManualPowerChange = onManualPowerChange,
                            onReferenceCopChange = onReferenceCopChange,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Yläreuna: näkymän nimi ja nopea tilayhteenveto.
 *
 * Palkki pysyy paikallaan, joten mittauksen tila on aina näkyvissä
 * riippumatta siitä, mikä näkymä on auki.
 */
@Composable
private fun TopBar(state: AppState, tab: AppTab) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                tab.label,
                style = MaterialTheme.typography.titleLarge,
                color = R1Colors.Text,
            )
            Text(
                "R1 Mittari · kylmäpiirin suorituskyky",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }
        StatusChip(
            label = if (state.measuring) "Mittaus käynnissä" else "Ei mittausta",
            ok = state.measuring,
        )
        Spacer(modifier = Modifier.width(8.dp))
        StatusChip(
            label = "Testo · ${state.testoStatusText}",
            ok = state.testoConnected,
        )
    }
}

/** Pieni tila-"pilleri" yläreunassa. */
@Composable
private fun StatusChip(label: String, ok: Boolean) {
    val bg = if (ok) R1Colors.OkBg else R1Colors.BgMuted
    val fg = if (ok) R1Colors.Success else R1Colors.TextMuted
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Vasen navigointipalkki. */
@Composable
private fun Sidebar(
    state: AppState,
    tab: AppTab,
    onTabChange: (AppTab) -> Unit,
    onLogout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(230.dp)
            .fillMaxHeight()
            .background(R1Colors.Header)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "R1 Mittari",
            style = MaterialTheme.typography.titleLarge,
            color = R1Colors.HeaderText,
        )
        Text(
            "Kylmäpiirin suorituskyky",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.HeaderSub,
        )

        Spacer(modifier = Modifier.height(6.dp))

        AppTab.entries.forEach { entry ->
            SidebarItem(
                label = entry.label,
                active = entry == tab,
                onClick = { onTabChange(entry) },
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        DeviceInfoCard(state = state, onSwitchUser = onLogout)
    }
}

/** Navigointiin kuuluva rivi. */
@Composable
private fun SidebarItem(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit = {},
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) R1Colors.Primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) R1Colors.HeaderText else R1Colors.HeaderTextSoft,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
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

/** Mittauksen ohjaus ja COP-lukema. */
@Composable
private fun MeasurementPanel(
    state: AppState,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    PanelCard(title = "Mittaus") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiTile(
                label = "COP",
                value = state.cop?.cop?.let { formatNumber(it, 2) } ?: "—",
                unit = "",
                accent = copAccent(state.cop?.cop),
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Kylmäteho",
                value = state.cop?.coolingCapacityKw?.let { formatNumber(it, 2) } ?: "—",
                unit = "kW",
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Sähköteho",
                value = state.cop?.electricalPowerKw?.let { formatNumber(it, 2) } ?: "—",
                unit = "kW",
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Ilmapuolen teho",
                value = state.evapCapacityKw?.let { formatNumber(it, 2) } ?: "—",
                unit = "kW",
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Ilmapuolen COP",
                value = state.sideCop?.let { formatNumber(it, 2) } ?: "—",
                unit = "",
                accent = copAccent(state.sideCop),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiTile(
                label = "Lauhdutinpuolen teho",
                value = state.condCapacityKw?.let { formatNumber(it, 2) } ?: "—",
                unit = "kW",
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Lauhduttimen lämmönluovutus",
                value = state.condSideCop?.let { formatNumber(it, 2) } ?: "—",
                unit = "",
                modifier = Modifier.weight(1f),
            )
            KpiTile(
                label = "Ilman kosteus",
                value = airHumidity(state)?.let { formatNumber(it, 0) } ?: "—",
                unit = "%",
                modifier = Modifier.weight(1f),
            )
        }

        // Näytetään käyttäjälle, miten tehot laskettiin.
        val methods = listOfNotNull(
            state.evapCapacityMethod?.let { "Höyrystin: $it" },
            state.condCapacityMethod?.let { "Lauhdutin: $it" },
        )
        if (methods.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                methods.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Mittaus käynnistyy myös ilman anturidataa - käyttäjälle kerrotaan,
        // ettei arvot päivity.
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

/** COP-lukeman väri riippuen arvosta. */
@Composable
private fun copAccent(cop: Double?): Color = when {
    cop == null -> R1Colors.TextMuted
    cop < 2.0 -> R1Colors.Danger
    cop < 3.0 -> R1Colors.Warning
    else -> R1Colors.Success
}

/**
 * Ilman suhteellinen kosteus (%) näytettävässä muodossa.
 *
 * Käytetään ensin höyrystinpuolen sisään tuloa, sitten yleistä kosteusta ja
 * lopuksi lauhdutinpuolen sisään tuloa.
 */
private fun airHumidity(state: AppState): Double? =
    state.sensors.evapAirInHumidityPct
        ?: state.sensors.humidityPct
        ?: state.sensors.condAirInHumidityPct

/** KPI-tiili. */
@Composable
private fun KpiTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    accent: Color = R1Colors.Text,
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgMuted),
        border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        value,
                        style = MaterialTheme.typography.headlineSmall,
                        color = accent,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (unit.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            unit,
                            style = MaterialTheme.typography.bodySmall,
                            color = R1Colors.TextSubtle,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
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
    onManualPowerChange: (Double?) -> Unit,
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
                            onManualPowerChange(it.toDoubleOrNull())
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
                ElectricalSource.Testo -> "Käytetään Testo-anturin tehokanavaa."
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
