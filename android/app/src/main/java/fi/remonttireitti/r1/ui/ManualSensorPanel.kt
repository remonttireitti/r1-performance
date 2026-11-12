package fi.remonttireitti.r1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Kertoo mittauspisteen lähteen: anturi, projekti tai ei mitattu.
 *
 * @param key mittauspiste
 * @param measured anturien lukemat
 * @param project projektin käsinsyötetyt arvot
 * @return kuvaus käyttäjälle
 */
private fun sensorHint(
    key: ManualSensorKey,
    measured: SensorSnapshot,
    project: SensorSnapshot,
): String {
    val fromSensor = key.read(measured)
    if (fromSensor != null) return "anturi: $fromSensor"
    val fromProject = key.read(project)
    if (fromProject != null) return "projekti: $fromProject · ei mitattu"
    return "anturi: ei mitattu"
}

/**
 * Käsinsyöttö puuttuville mittauspisteille.
 *
 * Näytetään vain ne pisteet, joista anturi ei lähetä lukemaa, sekä ne,
 * joihin on jo syötetty käsinarvo. Anturin arvo on aina ensisijainen:
 * käsinarvo täydentää vain sitä, mitä anturi ei mittaa.
 *
 * @param state sovelluksen tila
 * @param onManualSensorChange käsinarvon asetus
 * @param modifier asettelu
 */
@Composable
fun ManualSensorPanel(
    state: AppState,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val manual = state.manualSensors
    val measured = state.sensors
    val project = state.projectSensors
    val rows = ManualSensorKey.entries.filter { key ->
        key.read(manual) != null ||
            (key.read(measured) == null && key.read(project) == null)
    }
    if (rows.isEmpty()) return

    PanelCard(title = "Käsinsyöttö", modifier = modifier) {
        Text(
            "Anturin arvo on aina ensisijainen. Täytä vain ne mittauspisteet, " +
                "joista anturi ei lähetä lukemaa. Käsinarvo koskee vain tätä " +
                "analyysiä: sitä ei lähetetä pilveen eikä se kuulu trendiin.",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            rows.forEach { key ->
                var text by remember(key) {
                    mutableStateOf(key.read(manual)?.let { it.toString() } ?: "")
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(key.label, style = MaterialTheme.typography.labelLarge)
                        Text(
                            sensorHint(key, measured, project),
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.TextSubtle,
                        )
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = {
                            text = it
                            onManualSensorChange(key, it.trim().replace(',', '.').toDoubleOrNull())
                        },
                        label = { Text(key.unit) },
                        singleLine = true,
                        modifier = Modifier.width(140.dp),
                    )
                }
            }
        }
    }
}
