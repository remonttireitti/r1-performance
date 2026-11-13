package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.measurement.SensorStatus
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Projektin mittauspisteiden tarkistuslista.
 *
 * Lista näyttää jokaisen projektin vaatiman mittauspisteen ja sen tilan:
 * anturi on valmis, kun sille on annettu rooli ja siinä näkyy arvo. Näin
 * mittaaja voi asentaa anturit paikalleen ja seurata, alkaako lukema tulla
 * heti asennuksen jälkeen.
 *
 * @param state sovelluksen tila
 */
@Composable
fun ProjectPointsPanel(state: AppState) {
    val project = state.projects.firstOrNull { it.id == state.projectId } ?: return
    val requirements = ProjectRequirements.required(project)
    val sensors = state.effectiveSensors

    WebCard {
        WebSectionHead(
            kicker = "Projektin mittauspisteet",
            title = project.name,
            subtitle = "Anturi on valmis, kun rooli on annettu ja siinä näkyy arvo. " +
                "Asenna anturi paikalleen ja tarkista, että lukema alkaa tulla.",
        )
        Spacer(modifier = Modifier.height(10.dp))

        requirements.forEach { requirement ->
            val value = SensorStatus.valueOf(requirement.role, sensors)
            val channel = channelFor(state, requirement.role)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp)
                    .clip(WebCardShape)
                    .background(R1Colors.BgMuted)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        requirement.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = R1Colors.Text,
                    )
                    if (channel.isNotBlank()) {
                        Text(
                            channel,
                            style = MaterialTheme.typography.bodySmall,
                            color = R1Colors.TextMuted,
                        )
                    }
                }
                WebPill(
                    text = if (value != null) "LUKEMA ${fiNumber(value, 2)}" else "PUUTTUU",
                    tone = if (value != null) WebTone.Ok else WebTone.Warn,
                )
            }
        }
    }
}

/**
 * Anturin tunniste, joka on annettu roolille.
 *
 * @param state sovelluksen tila
 * @param role anturin rooli
 */
private fun channelFor(state: AppState, role: ProbeRole): String {
    val key = state.channelRoles.entries.firstOrNull { it.value == role }?.key ?: return ""
    val serial = key.substringBefore('#')
    val channel = key.substringAfter('#')
    val model = state.testoProbes.firstOrNull { it.serial == serial }?.model
    return if (model.isNullOrBlank()) channel else "$model · $channel"
}
