package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
 * Projektin nimi toimii itse valintana, joten sama tieto ei näy kahdessa
 * paikassa. Tilan pillerit rikkovat seuraavalle riville, joten ne eivät
 * karkaa ruudulta kapealla näytöllä.
 *
 * @param state sovelluksen tila
 * @param onSelectProject mittausprojektin valinta
 * @param onRefreshProjects projektivalitsimen avaus hakee listan uudelleen
 * @param onToggleRecording tallennuksen aloitus tai lopetus
 * @param onHeatingModeChange lämmitystoiminnon valinta
 * @param onToggleTheme teeman vaihto
 * @param onOpenUpdate uuden version lataus
 * @param onOpenTesto Testo-kortti Laitteet-välilehdellä
 * @param onOpenElectrical sähkömittarin kortti
 * @param onOpenCloud pilvikortti
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebTopBar(
    state: AppState,
    onSelectProject: (String?) -> Unit = {},
    onRefreshProjects: () -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onHeatingModeChange: (Boolean) -> Unit = {},
    onToggleTheme: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    onOpenTesto: () -> Unit = {},
    onOpenElectrical: () -> Unit = {},
    onOpenCloud: () -> Unit = {},
) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    val compact = isCompactWidth()
    val compactH = isCompactHeight()
    // Matala vaakanäyttö (puhelin vaaka): tilapillerit samalle riville otsikon kanssa.
    val inline = compactH && !compact
        val chips: @Composable () -> Unit = {
            if (compact) {
                HeaderChip(
                    label = state.recordingCaption(),
                    detail = "",
                    ok = state.recordingActive,
                    onClick = onToggleRecording,
                )
            }
            // ILP-tila tunnistetaan antureista eikä tätä vaihdeta käsin.
            if (project?.supportsHeatingMode() == true) {
                HeaderChip(
                    label = "TOIMINTO",
                    detail = when { state.defrosting -> "sulatus"; state.heatingMode -> "lämmitys"; else -> "jäähdytys" },
                    ok = !state.defrosting,
                )
            }
            HeaderChip(
                label = "TESTO",
                detail = state.testoStatusText,
                ok = state.testoConnected,
                onClick = onOpenTesto,
            )
            HeaderChip(
                label = "SÄHKÖ",
                detail = when {
                    state.powerConnected -> "mittasalkku"
                    state.shellyConnected -> "Shelly"
                    else -> "ei yhteyttä"
                },
                ok = state.powerConnected || state.shellyConnected,
                onClick = onOpenElectrical,
            )
            HeaderChip(
                label = "PILVI",
                detail = if (state.cloudConnected) "yhteydessä" else "ei yhteyttä",
                ok = state.cloudConnected,
                onClick = onOpenCloud,
            )
            // Saatavilla oleva päivitys näkyy yläreunassa, jotta käyttäjä
            // löytää sen ilman asetuksia.
            state.updateAvailable?.let { update ->
                HeaderChip(
                    label = "PÄÄVITYS",
                    detail = update.versionName,
                    ok = false,
                    onClick = onOpenUpdate,
                )
            }
            // Puhelimella alapalkin tilarivi on piilotettu, joten jako ja
            // lähettämättömät mittaukset näkyvät täällä.
            if (compact || compactH) {
                HeaderChip(
                    label = state.shareStatusText,
                    detail = "",
                    ok = state.shareStatusText.startsWith("Jakaa"),
                )
                if (state.pendingUpload > 0) {
                    HeaderChip(label = "${state.pendingUpload} odottaa", detail = "", ok = false)
                }
            }
        }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compactH) 6.dp else 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WebBrandMark(size = if (compact) 32 else 40)
            Spacer(modifier = Modifier.width(if (compact) 10.dp else 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (!compact && !compactH) {
                    WebKicker("BESTCOOL · KYLMÄÄPIRIIN ANALYSAATTORI")
                    Spacer(modifier = Modifier.height(2.dp))
                }
                ProjectTitle(
                    projects = state.projects,
                    selectedId = state.projectId,
                    loading = state.projectsLoading,
                    onSelect = onSelectProject,
                    onOpen = onRefreshProjects,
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
            if (inline) {
                Row(
                    modifier = Modifier.weight(1.4f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { chips() }
            }
            Spacer(modifier = Modifier.width(8.dp))
            ThemeToggleButton(dark = state.themeMode.isDark, onToggle = onToggleTheme)
            if (!compact) {
                Spacer(modifier = Modifier.width(8.dp))
                HeaderChip(
                    label = state.recordingCaption(),
                    detail = "",
                    ok = state.recordingActive,
                    onClick = onToggleRecording,
                )
            }
        }
        if (!inline) Spacer(modifier = Modifier.height(if (compactH || compact) 6.dp else 10.dp))
        if (inline) {
            // Pillerit ovat jo otsikkorivillä.
        } else if (compact) {
            // Puhelimella tilapillerit ovat yhdellä vieritettävällä rivillä,
            // jotta ne eivät vie useaa riviä sisällön päältä.
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { chips() }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { chips() }
        }
    }
}

/**
 * Teemanvaihtonappi yläreunassa.
 *
 * @param dark onko teema tumma
 * @param onToggle teeman vaihto
 */
@Composable
private fun ThemeToggleButton(dark: Boolean, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(R1Colors.BgSubtle)
            .clickable { onToggle() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
            contentDescription = if (dark) "Vaihda vaaleaan teemaan" else "Vaihda tummaan teemaan",
            tint = R1Colors.PrimaryText,
            modifier = Modifier.size(20.dp),
        )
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
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WebDot(ok, size = 8)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (ok) R1Colors.Success else R1Colors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
 * Mittausprojektin nimi ja valinta yläreunassa.
 *
 * Nimi on itse valinta, joten projektin nimi ei näy kahdessa paikassa ja
 * mittaus ei mene väärään projektiin.
 *
 * @param projects käyttäjän mittausprojektit
 * @param selectedId valittu projekti
 * @param loading haetaanko projektit juuri nyt
 * @param onSelect valinnan vaihto
 * @param onOpen valitsimen avaus
 */
@Composable
private fun ProjectTitle(
    projects: List<R1Project>,
    selectedId: String?,
    loading: Boolean,
    onSelect: (String?) -> Unit,
    onOpen: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = projects.firstOrNull { it.id == selectedId }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    open = true
                    onOpen()
                }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = selected?.name ?: "Ei mittausprojektia",
                style = if (isCompactWidth()) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = if (selected == null) R1Colors.TextMuted else R1Colors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // Nimi lyhenee ensin, jotta valintanuoli pysyy näkyvissä.
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = Icons.Filled.ExpandMore,
                contentDescription = "Valitse mittausprojekti",
                tint = R1Colors.TextMuted,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (loading) {
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Text("Haetaan projekteja…")
                        }
                    },
                    onClick = {},
                    enabled = false,
                )
            }
            if (!loading && projects.isEmpty()) {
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
    val compactH = isCompactHeight()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .padding(horizontal = 16.dp, vertical = if (compactH) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            WebDot(state.recordingActive, size = 8)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = state.recordingCaption(),
                style = MaterialTheme.typography.bodyLarge,
                color = if (state.recordingActive) R1Colors.Success else R1Colors.TextMuted,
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
