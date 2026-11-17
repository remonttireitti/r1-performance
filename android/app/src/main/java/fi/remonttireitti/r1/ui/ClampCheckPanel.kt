package fi.remonttireitti.r1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ClampCheck
import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import fi.remonttireitti.r1.measurement.clampCheck
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Pihtien tarkistus: L1, L2 ja L3.
 *
 * Sama näkymä Laitteet-kortissa ja Sähköteho-laatan avauksessa.
 * Luvut ovat mittarin jo lukemia arvoja.
 */
@Composable
fun ClampCheckPanel(
    electrical: ThreePhaseElectrical?,
    threePhase: Boolean,
    measuresPhases: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Pihtien tarkistus",
            style = MaterialTheme.typography.titleSmall,
            color = R1Colors.Text,
        )
        if (!measuresPhases) {
            Text(
                "Vaiheittainen tarkistus on Shelly- ja ESP32-mittarille. " +
                    "Teston pihti mittaa yhden vaiheen.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
            return@Column
        }
        if (electrical == null) {
            Text(
                "Odottaa mittaria",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
            return@Column
        }
        val check = clampCheck(electrical, threePhase)
        ClampSummary(check)
        if (!threePhase) {
            Text(
                "1-vaiheinen projekti: vain L1 tarkistetaan. Muut vaiheet eivät aiheuta varoitusta.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
        }
        check.phases.forEach { phase ->
            Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        phase.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = R1Colors.Text,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        "${fiNumber(phase.currentA, 2)} A · ${fiNumber(phase.voltageV, 1)} V · " +
                            "${fiNumber(phase.powerW, 1)} W · cos φ ${fiNumber(phase.powerFactor, 2)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (phase.inScope) R1Colors.Text else R1Colors.TextSubtle,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!phase.inScope) {
                    Text(
                        "Ei käytössä tässä projektissa",
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextSubtle,
                    )
                }
                phase.warnings.forEach { warning ->
                    Text(
                        warning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.Warning,
                    )
                }
            }
        }
    }
}

/** Vihreä yhteenveto, kun kaikki tarkistetut vaiheet ovat kunnossa. */
@Composable
private fun ClampSummary(check: ClampCheck) {
    Text(
        check.summary,
        style = MaterialTheme.typography.titleSmall,
        color = if (check.ok) R1Colors.Success else R1Colors.Warning,
        fontWeight = FontWeight.SemiBold,
    )
}
