package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.data.R1EquipmentType
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.data.measuresHighPressure
import fi.remonttireitti.r1.data.supportsHeatingMode
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Mittausprojektin valinta ja anturivaatimukset.
 *
 * Projektit luodaan ja määritellään web-käyttöliittymässä: laite, asiakas,
 * komponentit, sähkömittaus ja vaiheet. Tabletilla valitaan vain se, mihin
 * projektiin mittauksen näytteet tallennetaan, ja näytetään mitkä anturit
 * projektin mittaukseen tarvitaan.
 *
 * @param state sovelluksen tila
 * @param onSelectProject projektin valinta
 */
@Composable
fun ProjectPanel(
    state: AppState,
    onSelectProject: (String?) -> Unit,
    onHeatingModeChange: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
) {
    PanelCard(title = "Mittausprojekti") {
        Text(
            "Projekti määritellään verkkokäyttöliittymässä. Tässä valitaan, mihin " +
                "mittaus tallennetaan.",
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (state.projectError != null) {
            Text(
                state.projectError ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Danger,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (state.projects.isEmpty()) {
            Text(
                "Ei avoimia mittausprojekteja. Luo projekti verkkokäyttöliittymässä.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextSubtle,
            )
            return@PanelCard
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.projects.forEach { project ->
                ProjectRow(
                    project = project,
                    selected = state.projectId == project.id,
                    onSelect = { onSelectProject(project.id) },
                )
            }
        }

        val project = state.projects.firstOrNull { it.id == state.projectId } ?: return@PanelCard

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            projectSummary(project),
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Korkeapaine: ilmalämpöpumpuissa se jää usein mittaamatta.
        val highPressureMeasured = project.measuresHighPressure()
        Text(
            if (highPressureMeasured) {
                "Korkeapaine: mitataan (projektin asetuksesta)"
            } else {
                "Korkeapaine: ei mitata - COP lasketaan lämpötehosta"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (highPressureMeasured) R1Colors.TextMuted else R1Colors.Warning,
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Tallennusjakso: lukemat tallentuvat projektiin vain jakson aikana.
        Text(
            "Tallennus",
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeButton(
                label = if (state.recordingActive) "Lopeta tallennus" else "Aloita tallennus",
                selected = state.recordingActive,
                onClick = { if (state.recordingActive) onStopRecording() else onStartRecording() },
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            if (state.recordingActive) {
                "Tallennus käynnissä: lukemat tallentuvat tähän projektiin."
            } else {
                "Ennen tallennuksen aloittamista mittaus näkyy vain livenä eikä lukemia tallenneta."
            },
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
        if (state.recordingError != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                state.recordingError ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Danger,
            )
        }

        if (project.supportsHeatingMode()) {
        // Toiminto: ilmalämpöpumpussa (ILP) lämmityksessä lämpöteho
        // mitataan lauhduttimen puolelta.
        Text(
            "Mittauksen toiminto",
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeButton(
                label = "Jäähdytys",
                selected = !state.heatingMode,
                onClick = { onHeatingModeChange(false) },
            )
            ModeButton(
                label = "Lämmitys",
                selected = state.heatingMode,
                onClick = { onHeatingModeChange(true) },
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            if (state.heatingMode) {
                "Lämmitys: lämpöteho mitataan lauhduttimen puolelta."
            } else {
                "Jäähdytys: jäähdytysteho mitataan höyrystimen puolelta."
            },
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )

        }
        val cop = state.cop?.cop ?: if (state.heatingMode) state.condSideCop else state.sideCop
        if (cop != null) {
            Text(
                "Tehosuhde: ${"%.2f".format(cop)}" +
                    if (state.cop == null) " (laskettu lämpötehosta)" else "",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextSecondary,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val required = ProjectRequirements.required(project)
        val missing = ProjectRequirements.missing(project, state.channelRoles, state.sensors)

        Text(
            "Vaadittavat anturit ${required.size - missing.size}/${required.size}",
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            required.forEach { requirement ->
                val ok = requirement !in missing
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (ok) R1Colors.Success else R1Colors.Danger),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        requirement.label + if (ok) "" else " (puuttuu)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) R1Colors.TextSecondary else R1Colors.Warning,
                    )
                }
            }
        }

        if (missing.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Tallennusta ei aloiteta ennen kuin kaikki anturit ovat paikallaan. " +
                    "Anturien roolit määritellään tässä sovelluksessa (Anturit-välilehti).",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
        }
    }
}

/**
 * Yksi projekti valikossa.
 *
 * @param project projekti
 * @param selected onko projekti valittu
 * @param onSelect valinnan vaihto
 */
@Composable
private fun ProjectRow(
    project: R1Project,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val border = if (selected) R1Colors.Primary else R1Colors.Border
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .background(if (selected) R1Colors.BgSubtle else R1Colors.BgMuted)
            .clickable { onSelect() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (selected) R1Colors.Primary else R1Colors.Border),
        )
        Spacer(modifier = Modifier.size(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                project.name,
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
            )
            val site = project.siteLabel
            if (!site.isNullOrBlank()) {
                Text(
                    site,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
            }
        }
    }
}

/**
 * Toimintonappi (jäähdytys / lämmitys).
 *
 * @param label napin teksti
 * @param selected onko toiminto valittu
 * @param onClick napin painallus
 */
@Composable
private fun ModeButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) R1Colors.Primary else R1Colors.BgMuted,
            contentColor = if (selected) Color.White else R1Colors.TextSecondary,
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) R1Colors.Primary else R1Colors.Border,
        ),
    ) {
        Text(label)
    }
}

/**
 * Projektin kokoonpano yhdellä rivillä.
 *
 * @param project projekti
 */
private fun projectSummary(project: R1Project): String {
    val device = R1EquipmentType.fromValue(project.equipmentType).label
    val electrical = if (project.electricalEnabled) "sähkömittaus kyllä" else "ei sähkömittausta"
    return "$device · ${project.refrigerant} · $electrical"
}
