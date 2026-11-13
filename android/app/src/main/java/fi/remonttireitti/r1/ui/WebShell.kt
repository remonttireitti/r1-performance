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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.data.supportsHeatingMode
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Yläreunan ja alareunan rakenteet bc-smartappin verkkokäyttöliittymän mukaan.
 *
 * Verkkosivun R1-projektin sivulla on ylhäällä brändi, projektin nimi ja
 * tilan pillerit, ja sisältö on valkoisina kortteina. Tabletilla sivut vaihtuvat
 * alapalkista, koska niitä on kuusi.
 */

/**
 * Yläreuna: brändi, mittausprojekti, tilan pillerit ja tallennuksen kytkin.
 *
 * @param state sovelluksen tila
 * @param onSelectProject mittausprojektin valinta
 * @param onToggleRecording tallennuksen aloitus tai lopetus
 * @param onHeatingModeChange lämmitystoiminnon valinta
 */
@Composable
fun WebTopBar(
    state: AppState,
    onSelectProject: (String?) -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onHeatingModeChange: (Boolean) -> Unit = {},
) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WebBrandMark(size = 40)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                WebKicker("BESTCOOL · KYLMÄÄPIRIIN ANALYSAATTORI")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = project?.name ?: "R1 Mittari",
                    style = MaterialTheme.typography.titleLarge,
                    color = R1Colors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val details = listOfNotNull(
                    project?.siteLabel?.takeIf { it.isNotBlank() },
                    project?.equipmentType?.takeIf { it.isNotBlank() },
                    state.refrigerant.takeIf { it.isNotBlank() },
                )
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            HeaderChip(
                label = if (state.recordingActive) "TALLENNUS" else "EI TALLENNETA",
                detail = if (state.recordingActive) "käynnissä" else "aloita",
                ok = state.recordingActive,
                onClick = onToggleRecording,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProjectSelector(
                projects = state.projects,
                selectedId = state.projectId,
                onSelect = onSelectProject,
            )
            // Lämmitystoiminto vain ilmalämpöpumpuissa, kuten PC-sovelluksessa.
            if (project?.supportsHeatingMode() == true) {
                HeaderChip(
                    label = "TOIMINTO",
                    detail = if (state.heatingMode) "lämmitys" else "jäähdytys",
                    ok = state.heatingMode,
                    onClick = { onHeatingModeChange(!state.heatingMode) },
                )
            }
            HeaderChip(label = "TESTO", detail = state.testoStatusText, ok = state.testoConnected)
            HeaderChip(
                label = "SÄHKÖ",
                detail = if (state.powerConnected) "kytketty" else "ei yhteyttä",
                ok = state.powerConnected,
            )
            HeaderChip(
                label = "PILVI",
                detail = if (state.cloudConnected) "yhteydessä" else "ei yhteyttä",
                ok = state.cloudConnected,
            )
        }
    }
}

/**
 * Tilan pilleri yläreunassa.
 *
 * @param label merkin nimi
 * @param detail lisätieto
 * @param ok onko tila kunnossa
 * @param onClick napsautus, kun pilliä painetaan
 */
@Composable
private fun HeaderChip(
    label: String,
    detail: String,
    ok: Boolean,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (ok) R1Colors.OkBg else R1Colors.BgSubtle)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WebDot(ok, size = 8)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (ok) R1Colors.Success else R1Colors.TextMuted,
        )
        if (detail.isNotBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Mittausprojektin valinta yläreunassa.
 *
 * Valinta on aina näkyvissä, joten mittaus ei mene väärään projektiin.
 *
 * @param projects käyttäjän mittausprojektit
 * @param selectedId valittu projekti
 * @param onSelect valinnan vaihto
 */
@Composable
private fun ProjectSelector(
    projects: List<R1Project>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = projects.firstOrNull { it.id == selectedId }
    Box {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(R1Colors.BgSubtle)
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WebKicker("PROJEKTI", color = R1Colors.TextMuted)
            Text(
                text = selected?.name ?: "Ei mittausprojektia",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (projects.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("Ei avoimia mittausprojekteja") },
                    onClick = { open = false },
                )
            }
            projects.forEach { project ->
                DropdownMenuItem(
                    text = { Text(project.name) },
                    onClick = {
                        onSelect(project.id)
                        open = false
                    },
                )
            }
        }
    }
}

/**
 * Alareuna: mittauksen tila, pilvi ja kello.
 *
 * @param state sovelluksen tila
 */
@Composable
fun WebStatusStrip(state: AppState) {
    val sharing = state.shareStatusText.startsWith("Jakaa")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            WebDot(state.measuring, size = 8)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (state.measuring) "Mittaus käynnissä" else "Ei mittausta",
                style = MaterialTheme.typography.bodySmall,
                color = if (state.measuring) R1Colors.Success else R1Colors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.pendingUpload > 0) {
            WebPill("${state.pendingUpload} odottaa", WebTone.Warn)
        }
        WebDot(sharing, size = 8)
        Text(
            text = state.shareStatusText,
            style = MaterialTheme.typography.labelSmall,
            color = if (sharing) R1Colors.Success else R1Colors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = state.clockText,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextMuted,
            fontFamily = FontFamily.Monospace,
        )
    }
}
