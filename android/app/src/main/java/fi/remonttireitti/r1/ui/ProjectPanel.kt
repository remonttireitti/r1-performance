package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
 * Mittausprojektit ja asiakkaat luodaan verkkokäyttöliittymässä. Tämä
 * sovellus valitsee käynnissä olevan mittauksen, määrittelee anturien roolit
 * ja käynnistää tallennuksen.
 *
 * @param state sovelluksen tila
 * @param onHeatingModeChange lämmitystoiminnon valinta
 * @param onStartRecording tallennuksen aloitus
 * @param onStopRecording tallennuksen lopetus
 */
@Composable
fun ProjectPanel(
    state: AppState,
    onHeatingModeChange: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
) {
    PanelCard(title = "Mittausprojekti") {
        Text(
            "Mittausprojekti ja asiakas luodaan verkkokäyttöliittymässä. " +
                "Täältä valitaan käynnissä oleva mittaus ja käynnistetään tallennus.",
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
                "Ei avoimia mittausprojekteja. Luo mittaus " +
                    "verkkokäyttöliittymässä.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextSubtle,
            )
            return@PanelCard
        }

        // Projektin valinta on yläreunassa, kuten PC-sovelluksessa.
        val project = state.projects.firstOrNull { it.id == state.projectId }
        if (project == null) {
            Text(
                "Mittausprojektia ei ole valittu. Valitse se yläreunan " +
                    "\"MITTAUS / PROJEKTI\" -valikosta.",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextSubtle,
            )
            return@PanelCard
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            projectSummary(project, state.compressors[project.compressorModelId]),
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Korkeapaine: ILP:ssä se jää usein mittaamatta.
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
        Text(
            when {
                state.ilpManualMode == true -> "Toimintatila · käsin valittu"
                state.ilpManualMode == false -> "Toimintatila · käsin valittu"
                else -> "Toimintatila · automaattinen"
            },
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.clip(CircleShape).background(if (state.defrosting) R1Colors.WarnBg else R1Colors.BgSubtle).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(when { state.defrosting -> "SULATUS"; state.heatingMode -> "LÄMMITYS"; else -> "JÄÄHDYTYS" }, style = MaterialTheme.typography.labelLarge, color = if (state.defrosting) R1Colors.Warning else R1Colors.Success)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            when {
                state.ilpManualMode != null ->
                    "Tila on valittu projektin asetuksista ja se ohjaa laskentaa."
                else ->
                    "Tila ja lämmönvaihtimien roolit tunnistetaan lämpötiloista."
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

        val plan = state.measurementPlan
        val required = ProjectRequirements.required(project)
        val missing = ProjectRequirements.missing(project, state.channelRoles, state.sensors)
        // Mittauskokoonpanon ollessa mitattavat paikat ovat sen paikat.
        val missingSlots = plan?.let { ProjectRequirements.missingSlots(it, state.sensors) }.orEmpty()

        Text(
            if (plan != null) {
                "Vaadittavat mittauspaikat ${plan.slots.size - missingSlots.size}/${plan.slots.size}"
            } else {
                "Vaadittavat anturit ${required.size - missing.size}/${required.size}"
            },
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (plan != null) {
                plan.slots.forEach { slot ->
                    val ok = slot !in missingSlots
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (ok) R1Colors.Success else R1Colors.Danger),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            slot.label + if (ok) "" else " (puuttuu)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) R1Colors.TextSecondary else R1Colors.Warning,
                        )
                    }
                }
            } else {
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
        }

        if (if (plan != null) missingSlots.isNotEmpty() else missing.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                if (plan != null) {
                    "Tallennusta ei aloiteta ennen kuin kaikki mittauspaikat ovat paikallaan. " +
                        "Paikat määritellään tässä sovelluksessa (Anturit-välilehti)."
                } else {
                    "Tallennusta ei aloiteta ennen kuin kaikki anturit ovat paikallaan. " +
                        "Anturien roolit määritellään tässä sovelluksessa (Anturit-välilehti)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.Warning,
            )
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
private fun projectSummary(
    project: R1Project,
    compressor: fi.remonttireitti.r1.compressor.Compressor? = null,
): String {
    val device = R1EquipmentType.fromValue(project.equipmentType).label
    val electrical = if (project.electricalEnabled) "sähkömittaus kyllä" else "ei sähkömittausta"
    val comp = compressor?.let { " · ${it.displayName} (${compressorTypeLabel(it.compressorType)})" } ?: ""
    return "$device · ${project.refrigerant} · $electrical$comp"
}

/**
 * Kompressorityypin suomenkielinen nimi.
 *
 * Tyyppi määrää käytettävän volumetrisen hyötysuhteen, joten sen näyttäminen
 * kertoo käyttäjälle suoraan, mitä arvoa massavirran arviointi käyttää.
 */
private fun compressorTypeLabel(type: String?): String = when (type) {
    "rotary" -> "rotaatio"
    "twin-rotary" -> "kaksoisrotaatio"
    "scroll" -> "scroll"
    "reciprocating" -> "mäntä"
    "screw" -> "ruuvi"
    else -> "tyyppi ei tiedossa"
}
