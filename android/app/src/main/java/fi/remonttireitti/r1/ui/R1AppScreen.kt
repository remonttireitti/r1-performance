package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.SupplyPhase
import fi.remonttireitti.r1.testo.TestoLiveParser
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tablet-sovelluksen päänäkymä.
 *
 * Rakenne jäljittelee bc-smartappin verkko-UI:tä: vasemmalla navigointi,
 * oikealla sisältö paneeleina.
 */
@Composable
fun R1AppScreen(
    state: AppState,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit,
    onStartMeasurement: () -> Unit,
    onStopMeasurement: () -> Unit,
    onProbeRoleChange: (String, ProbeRole) -> Unit,
    onRefrigerantChange: (String) -> Unit,
    onDeviceTypeChange: (DeviceType) -> Unit,
    onSupplyPhaseChange: (SupplyPhase) -> Unit,
    onTestoHostChange: (String?) -> Unit,
) {
    if (!state.loggedIn) {
        LoginScreen(state = state, onLogin = onLogin)
        return
    }

    Row(modifier = Modifier.fillMaxSize().background(R1Colors.BgPage)) {
        Sidebar(state = state, onLogout = onLogout)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ConnectionPanel(state = state, onTestoHostChange = onTestoHostChange)
            MeasurementPanel(
                state = state,
                onStart = onStartMeasurement,
                onStop = onStopMeasurement,
            )
            ProbePanel(state = state, onProbeRoleChange = onProbeRoleChange)
            ConfigPanel(
                state = state,
                onRefrigerantChange = onRefrigerantChange,
                onDeviceTypeChange = onDeviceTypeChange,
                onSupplyPhaseChange = onSupplyPhaseChange,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

/** Vasen navigointipalkki. */
@Composable
private fun Sidebar(state: AppState, onLogout: () -> Unit) {
    Column(
        modifier = Modifier
            .width(230.dp)
            .fillMaxHeight()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "R1 Mittari",
            style = MaterialTheme.typography.titleLarge,
            color = R1Colors.Primary,
        )
        Text(
            "Kylmäpiirin suorituskyky",
            style = MaterialTheme.typography.bodySmall,
        )

        Spacer(modifier = Modifier.height(6.dp))

        SidebarItem("Mittaus", active = true)
        SidebarItem("Anturit")
        SidebarItem("Asetukset")

        Spacer(modifier = Modifier.weight(1f))

        DeviceInfoCard(state)
        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
        ) {
            Text("Kirjaudu ulos")
        }
    }
}

/** Navigointiin kuuluva rivi. */
@Composable
private fun SidebarItem(label: String, active: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) R1Colors.Primary else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) Color.White else R1Colors.TextSecondary,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** Laitteen tunnukset. */
@Composable
private fun DeviceInfoCard(state: AppState) {
    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgMuted),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Tämä laite", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                state.deviceName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                state.hardwareId,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = R1Colors.TextSubtle,
            )
            Spacer(modifier = Modifier.height(8.dp))
            StatusLine(
                label = "Testo Smart",
                ok = state.testoConnected,
                detail = buildString {
                    append(state.testoHost ?: "ei yhteyttä")
                    state.testoTransport?.let { append(" · $it") }
                },
            )
            StatusLine(
                label = "Sähkömittaus",
                ok = state.powerConnected,
                detail = if (state.powerConnected) "ESP32" else "ei yhteyttä",
            )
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
                    .background(if (ok) R1Colors.Success else R1Colors.BorderStrong),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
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
                value = if (state.testoConnected) {
                    "${state.testoProbes.size} anturia"
                } else {
                    "Ei yhteyttä"
                },
                detail = state.testoHost ?: "Odottaa yhteyttä",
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
                value = if (state.syncError != null) "Virhe" else "Kunnossa",
                detail = state.lastSyncAt?.let { "Viimeisin ${formatTime(it)}" }
                    ?: "Ei vielä lähetty",
                ok = state.syncError == null && state.lastSyncAt != null,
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
        }

        Spacer(modifier = Modifier.height(14.dp))

        TestoSourceBlock(state = state, onTestoHostChange = onTestoHostChange)
    }
}

/**
 * Testo Smart -lähteen valinta.
 *
 * Anturidata tulee iPhone 16:n Testo Smart -sovelluksesta WiFin yli.
 * Osoite löytyy yleensä automaattisesti (discovery-broadcast), mutta
 * käsin syötetty IP toimii varmana varavaihtoehtona.
 */
@Composable
private fun TestoSourceBlock(
    state: AppState,
    onTestoHostChange: (String?) -> Unit,
) {
    var draft by remember { mutableStateOf(state.testoManualHost.orEmpty()) }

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
            buildString {
                append("Lähde: ${state.testoSource}")
                state.testoHost?.let { append(" · $it") }
                state.testoTransport?.let { append(" · $it") }
                state.testoAppVersion?.let { append(" · Testo $it") }
            },
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
        )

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
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgMuted),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (ok) R1Colors.Success else R1Colors.BorderStrong),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
            }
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
                label = "Massavirta",
                value = state.cop?.massFlowKgS?.let { formatNumber(it, 3) } ?: "—",
                unit = "kg/s",
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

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
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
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

/** Anturien listaus ja roolien jako. */
@Composable
private fun ProbePanel(
    state: AppState,
    onProbeRoleChange: (String, ProbeRole) -> Unit,
) {
    PanelCard(title = "Anturit") {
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
            ProbeRow(
                probe = probe,
                role = state.probeRoles[probe.serial],
                onRoleChange = { onProbeRoleChange(probe.serial, it) },
            )
        }
    }
}

/** Yksi anturirivi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProbeRow(
    probe: TestoLiveParser.ProbeChannel,
    role: ProbeRole?,
    onRoleChange: (ProbeRole) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val temperature = TestoLiveParser.temperatureC(probe)
    val pressure = TestoLiveParser.pressureBarG(probe)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(6.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    probe.model,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    probe.serial,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = R1Colors.TextSubtle,
                )
            }
            Text(
                buildString {
                    temperature?.let { append("${formatNumber(it, 1)} °C") }
                    pressure?.let {
                        if (isNotEmpty()) append("  ·  ")
                        append("${formatNumber(it, 2)} bar(g)")
                    }
                    if (isEmpty()) append("Ei lukemaa")
                },
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = R1Colors.TextSecondary,
            )
        }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = role?.label ?: "Valitse rooli",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .width(230.dp)
                    .menuAnchor(),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                ProbeRole.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            onRoleChange(option)
                            expanded = false
                        },
                    )
                }
            }
        }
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
    var refrigerant by remember { mutableStateOf(state.cop?.let { "" } ?: "R410A") }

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
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))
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
