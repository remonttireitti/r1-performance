package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.PressureTest
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Tiiveys- ja tyhjiöintikokeen oma mittausnäkymä.
 *
 * Näyttää valitut paineet (tiiveys: matala/korkea, tyhjiöinti: vain Teston
 * alipaine), neljä PT1000-lämpötilaa tunnisteineen, keston, trendin,
 * lähtöpisteen ja kokeen oman arvion. Kylmäpiirin kaaviota,
 * Log p-h:ta tai COP-laskentaa ei näytetä.
 */
@Composable
fun PressureTestLivePage(
    state: AppState,
    project: R1Project,
    kind: PressureTest.Kind,
    onSetPressureChannels: (Boolean, Boolean) -> Unit,
    onOpenProject: () -> Unit,
) {
    val sensors = state.effectiveSensors
    val channels = PressureTest.channelsOf(project)
    val labels = PressureTest.labelsOf(project)
    val baseline = PressureTest.parseBaseline(project.testBaseline)
    val samples = remember(state.history) { PressureTest.samplesFromHistory(state.history) }
    val result = remember(kind, samples, baseline, channels, sensors) {
        val now = state.history.lastOrNull()?.tMillis ?: System.currentTimeMillis()
        val live = samples + PressureTest.Sample(
            tMillis = now,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            vacuumMbar = PressureTest.vacuumMbarFromGauge(sensors.vacuumBarG),
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tExpansionOutC = sensors.tExpansionOutC,
            tLiquidC = sensors.tLiquidC,
        )
        PressureTest.evaluate(kind, live, baseline, channels)
    }
    val title = if (kind == PressureTest.Kind.Tightness) "Tiiveyskoe" else "Tyhjiöinti"
    val allowedKeys = pressureTestTrendKeys(kind, channels)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PanelCard(title = title) {
            Text(
                project.name,
                style = MaterialTheme.typography.titleSmall,
                color = R1Colors.Text,
            )
            Text(
                if (kind == PressureTest.Kind.Tightness) {
                    "Valitse matala- ja/tai korkeapaine. Jokaisella kanavalla on oma lähtöpiste ja poikkeama."
                } else {
                    "Arvio käyttää vain Teston alipainemittaria. ESP-paineantureita ei käytetä, koska ne mittaavat ylipainetta."
                },
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
            Spacer(modifier = Modifier.height(8.dp))
            WebGhostButton(
                text = "Vaihda projekti",
                onClick = onOpenProject,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (kind == PressureTest.Kind.Tightness) {
            PanelCard(title = "Painekanavat") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = channels.low,
                        onClick = { onSetPressureChannels(!channels.low, channels.high) },
                        label = { Text("Matalapaine") },
                    )
                    FilterChip(
                        selected = channels.high,
                        onClick = { onSetPressureChannels(channels.low, !channels.high) },
                        label = { Text("Korkeapaine") },
                    )
                }
            }
        }

        if (kind == PressureTest.Kind.Vacuum) {
            val vacuum = PressureTest.vacuumMbarFromGauge(sensors.vacuumBarG)
            val start = baseline?.low?.pressure
            val deviation = if (vacuum != null && start != null) vacuum - start else null
            PressureMetricCard(
                title = "Teston alipaine",
                current = vacuum?.let { "${fiNumber(it, 2)} mbar" } ?: "Ei mitattu",
                start = start?.let { "${fiNumber(it, 2)} mbar" },
                deviation = deviation?.let { "${signed(it)} mbar" },
            )
        } else {
            if (channels.low) {
                val channel = result.channels.firstOrNull { it.channel == "low" }
                PressureMetricCard(
                    title = "Matalapaine",
                    current = sensors.pLowBarG?.let { "${fiNumber(it, 3)} bar(g)" } ?: "Ei mitattu",
                    start = channel?.startBarG?.let { "${fiNumber(it, 3)} bar(g)" },
                    rawChange = channel?.rawChangeBar?.let { PressureTest.formatChange(it, "mbar") },
                    correctedChange = channel?.correctedChangeBar?.let { PressureTest.formatChange(it, "mbar") },
                    rate = channel?.rateBarPerHour?.let { PressureTest.formatChange(it, "mbar/h") },
                )
            }
            if (channels.high) {
                val channel = result.channels.firstOrNull { it.channel == "high" }
                PressureMetricCard(
                    title = "Korkeapaine",
                    current = sensors.pHighBarG?.let { "${fiNumber(it, 3)} bar(g)" } ?: "Ei mitattu",
                    start = channel?.startBarG?.let { "${fiNumber(it, 3)} bar(g)" },
                    rawChange = channel?.rawChangeBar?.let { PressureTest.formatChange(it, "mbar") },
                    correctedChange = channel?.correctedChangeBar?.let { PressureTest.formatChange(it, "mbar") },
                    rate = channel?.rateBarPerHour?.let { PressureTest.formatChange(it, "mbar/h") },
                )
            }
            val delta = result.channels.firstOrNull { it.deltaTempK != null }?.deltaTempK
            Text(PressureTest.formatDeltaTemp(delta), style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
            Text(PressureTest.toleranceLabel(), style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
        }

        PanelCard(title = "Lämpötilat (PT1000)") {
            TempRow("t_suction_c", sensors.tSuctionC, labels)
            TempRow("t_discharge_c", sensors.tDischargeC, labels)
            TempRow("t_expansion_out_c", sensors.tExpansionOutC, labels)
            TempRow("t_liquid_c", sensors.tLiquidC, labels)
            val mean = listOfNotNull(
                sensors.tSuctionC,
                sensors.tDischargeC,
                sensors.tExpansionOutC,
                sensors.tLiquidC,
            )
            if (mean.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Keskiarvo ${fiNumber(mean.average(), 1)} °C",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
        }

        PanelCard(title = "Koe") {
            Text(
                "Kesto ${formatDuration(result.durationSeconds)}",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
            )
            if (baseline == null) {
                Text(
                    "Lähtöpiste on ensimmäinen lukema tallennuksen alkaessa. Arvio alkaa siitä hetkestä.",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            } else {
                Text(
                    "Lähtöpiste on tallennuksen alku${baseline.at?.let { " $it" } ?: ""}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
        }

        PressureTestVerdictBanner(kind = kind, result = result)

        TrendCombinedChartCard(
            history = state.history,
            allowedKeys = allowedKeys,
        )
    }
}

/** Tulokset-välilehden arvio ilman kylmäpiirin diagnoosia. */
@Composable
fun PressureTestResultsPage(
    project: R1Project,
    kind: PressureTest.Kind,
    history: List<HistoryPoint>,
) {
    val channels = PressureTest.channelsOf(project)
    val baseline = PressureTest.parseBaseline(project.testBaseline)
    val samples = remember(history) { PressureTest.samplesFromHistory(history) }
    val result = remember(kind, samples, baseline, channels) {
        PressureTest.evaluate(kind, samples, baseline, channels)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PressureTestVerdictBanner(kind = kind, result = result)
        TrendCombinedChartCard(
            history = history,
            allowedKeys = pressureTestTrendKeys(kind, channels),
        )
    }
}

@Composable
private fun PressureTestVerdictBanner(kind: PressureTest.Kind, result: PressureTest.Result) {
    val (bg, fg) = when (result.verdict) {
        PressureTest.Verdict.Pass -> R1Colors.OkBg to R1Colors.Success
        PressureTest.Verdict.Fail, PressureTest.Verdict.Moisture -> R1Colors.WarnBg to R1Colors.Danger
        PressureTest.Verdict.Incomplete -> R1Colors.WarnBg to R1Colors.Warning
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            result.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
        Text(result.summary, style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
        result.notes.forEach { note ->
            Text(note, style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
        }
        result.durationSeconds?.let {
            Text("Kesto ${formatDuration(it)}", style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
        }
    }
}

@Composable
private fun PressureMetricCard(
    title: String,
    current: String,
    start: String?,
    deviation: String? = null,
    rawChange: String? = null,
    correctedChange: String? = null,
    rate: String? = null,
) {
    PanelCard(title = title) {
        Text(
            current,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = R1Colors.Text,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Lähtöpiste", style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                Text(start ?: "–", style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
            }
            if (rawChange != null || correctedChange != null || rate != null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Raaka muutos", style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                    Text(rawChange ?: "–", style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
                    Text("Lämpötilakorjattu muutos", style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                    Text(correctedChange ?: "–", style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
                    Text("Muutos", style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                    Text(rate ?: "–", style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Poikkeama", style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                    Text(deviation ?: "–", style = MaterialTheme.typography.bodyMedium, color = R1Colors.Text)
                }
            }
        }
    }
}

@Composable
private fun TempRow(key: String, value: Double?, labels: Map<String, String>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            PressureTest.labelFor(key, labels),
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
            modifier = Modifier.weight(1f),
        )
        Text(
            value?.let { "${fiNumber(it, 1)} °C" } ?: "Ei mitattu",
            style = MaterialTheme.typography.bodyMedium,
            color = if (value == null) R1Colors.TextMuted else R1Colors.Text,
        )
    }
}

private fun pressureTestTrendKeys(kind: PressureTest.Kind, channels: PressureTest.Channels): Set<String> {
    val keys = mutableSetOf(
        "t_suction_c",
        "t_discharge_c",
        "t_expansion_out_c",
        "t_liquid_c",
    )
    if (kind == PressureTest.Kind.Vacuum) {
        keys += "vacuum_mbar"
    } else {
        if (channels.low) keys += "p_low_barg"
        if (channels.high) keys += "p_high_barg"
    }
    return keys
}

private fun formatDuration(seconds: Double?): String {
    if (seconds == null) return "–"
    val total = seconds.toInt().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    return if (hours > 0) {
        "${hours} h ${minutes} min ${secs} s"
    } else {
        "${minutes} min ${secs} s"
    }
}

private fun signed(value: Double): String {
    val text = fiNumber(value, 3)
    return if (value > 0) "+$text" else text
}
