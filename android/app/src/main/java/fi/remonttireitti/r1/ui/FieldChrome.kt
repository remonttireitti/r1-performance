package fi.remonttireitti.r1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.data.R1EquipmentType
import fi.remonttireitti.r1.data.supportsHeatingMode
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Kenttäkäytön yhteiset palat: valmiuslista, laitekortti, virhe ja projektin lukutila.
 *
 * Kosketuskohteet ovat vähintään 48 dp, päätoiminnot 56 dp.
 */

/** Tilapisteen väri. */
@Composable
fun readyColor(tone: ReadyTone): Color = when (tone) {
    ReadyTone.Ready -> R1Colors.Success
    ReadyTone.Missing -> R1Colors.Danger
    ReadyTone.Idle -> R1Colors.Neutral
}

/**
 * Valmius yhtenä rivinä mittausarvojen yhteydessä.
 *
 * Rivi näyttää tilapisteet ja puutelistan. Napautus avaa rivit, joista
 * pääsee laitekorttiin. Tallennusnappi on sivun alareunassa, jotta se ei
 * työnnä mittareita alas.
 */
@Composable
fun ReadinessStrip(
    rows: List<ReadyRow>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRow: (ReadyRow) -> Unit,
) {
    val text = readinessStripText(rows)
    val tone = if (missingReadyTitles(rows).isEmpty()) ReadyTone.Ready else ReadyTone.Missing
    WebCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            rows.forEach { row ->
                StatusDot(row.tone)
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = readyColor(tone),
                modifier = Modifier.weight(1f),
            )
            Text(
                if (expanded) "Sulje" else "Avaa",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.PrimaryText,
            )
        }
        if (expanded) {
            Text(
                "Tabletti välittää lukemat mittareilta bc-smartappiin. " +
                    "Tallennus voidaan aloittaa, vaikka jokin kohta puuttuisi.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onRow(row) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(row.tone)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.title, style = MaterialTheme.typography.titleSmall, color = R1Colors.Text)
                        Text(row.status, style = MaterialTheme.typography.bodyMedium, color = R1Colors.TextMuted)
                    }
                }
            }
        }
    }
}

/**
 * Tallennuksen aloitus ja lopetus sivun alareunassa.
 *
 * Nappi pysyy näkyvissä, kun mittaukset vieritetään. Se ei ole mittareiden
 * yläpuolella.
 */
@Composable
fun RecordingActionBar(
    recordingActive: Boolean,
    caption: String,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(R1Colors.BgPage),
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(R1Colors.Border),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (isCompactHeight()) 4.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (recordingActive) {
                val compact = isCompactWidth()
                if (compact) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.titleMedium,
                        color = R1Colors.Success,
                        maxLines = 2,
                    )
                    WebPrimaryButton(
                        text = "Lopeta tallennus",
                        onClick = onStop,
                        danger = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            caption,
                            style = MaterialTheme.typography.titleMedium,
                            color = R1Colors.Success,
                            modifier = Modifier.weight(1f),
                        )
                        WebPrimaryButton(
                            text = "Lopeta tallennus",
                            onClick = onStop,
                            danger = true,
                        )
                    }
                }
            } else {
                WebPrimaryButton(
                    text = "Aloita tallennus",
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Värillinen tilapiste. */
@Composable
private fun StatusDot(tone: ReadyTone) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(readyColor(tone)),
    )
}

/**
 * Laitekortti: kiinni ollessaan vain nimi ja tila, auki ollessaan yksityiskohdat.
 *
 * Avattu kortti tuodaan näkyviin, jotta yläreunan pilleristä pääsee suoraan siihen.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CollapsibleDeviceCard(
    title: String,
    status: String,
    tone: ReadyTone,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(expanded) {
        if (expanded) bring.bringIntoView()
    }
    WebCard(modifier = Modifier.bringIntoViewRequester(bring)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(tone)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = R1Colors.Text)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = R1Colors.TextMuted)
            }
            Text(
                if (expanded) "Sulje" else "Avaa",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.PrimaryText,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        if (expanded) {
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

/**
 * Virhe ystävällisenä lauseena. Raakaviesti on Lisätiedot-osion takana.
 */
@Composable
fun FriendlyErrorBlock(raw: String?, place: ErrorPlace) {
    val error = friendlyError(raw, place) ?: return
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            error.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Danger,
        )
        if (error.detail != error.summary) {
            var open by remember(error.detail) { mutableStateOf(false) }
            TextButton(
                onClick = { open = !open },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(if (open) "Piilota lisätiedot" else "Lisätiedot")
            }
            if (open) {
                Text(
                    error.detail,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = R1Colors.TextMuted,
                )
            }
        }
    }
}

/**
 * Projektin asetukset lukutilassa.
 *
 * Kylmäaine, syöttövaihe ja mittausprofiili tulevat web-projektista.
 * Ilma-ilmalämpöpumpun toimintatila tunnistetaan mittausarvoista.
 */
@Composable
fun ProjectFactsCard(state: AppState) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    WebCard {
        WebSectionHead(
            kicker = "Web-projekti",
            title = project?.name ?: "Ei mittausprojektia",
            subtitle = WEB_EDIT_HINT,
        )
        Spacer(modifier = Modifier.height(10.dp))
        if (project == null) {
            Text(
                "Valitse mittausprojekti Mittaus-välilehden valmiuslistasta. " +
                    "Projekti luodaan bc-smartappissa.",
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.TextMuted,
            )
            return@WebCard
        }
        FactLine("Kylmäaine", project.refrigerant.ifBlank { state.refrigerant })
        FactLine("Syöttövaihe", state.supplyPhase.label)
        FactLine("Laite", R1EquipmentType.fromValue(project.equipmentType).label)
        FactLine(
            "Mittausprofiili",
            webProfileLabel(project.equipmentType, project.highPressureMeasured),
        )
        FactLine("Sähkömittari", state.electricalSource.label)
        val mode = when {
            project.supportsHeatingMode() && state.defrosting -> "Sulatus"
            project.supportsHeatingMode() && state.heatingMode -> "Lämmitys"
            project.supportsHeatingMode() -> "Jäähdytys"
            else -> "Jäähdytys"
        }
        FactLine("Toiminto", mode)
        Spacer(modifier = Modifier.height(8.dp))
        WebHintText(
            "Kylmäaine, syöttövaihe, mittausprofiili ja käsinpisteet tulevat web-projektista. " +
                WEB_EDIT_HINT + ". Sähkömittarin osoite tallennetaan Laitteet-välilehdeltä, " +
                "koska web ei ole lähiverkossa." +
                if (project.supportsHeatingMode()) {
                    " Käyttötila tunnistetaan automaattisesti yksiköiden lämpötiloista."
                } else {
                    ""
                },
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
        )
    }
}

/** Yksi lukutilan rivi. */
@Composable
private fun FactLine(label: String, value: String) {
    // Kapealla näytöllä tai isolla fontilla nimi ja arvo pinotaan päällekkäin,
    // jotta nimi ei purkaudu yhden kirjaimen sarakkeeksi.
    val stacked = isCompactWidth() &&
        (LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f)
    if (stacked) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
            Text(
                value,
                style = MaterialTheme.typography.titleSmall,
                color = R1Colors.Text,
                fontWeight = FontWeight.SemiBold,
            )
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.TextMuted,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            color = R1Colors.Text,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = if (isCompactWidth()) Modifier.weight(1.3f) else Modifier,
        )
    }
}

/**
 * Käsinarvo yhdelle mittauspisteelle.
 *
 * Anturin arvo on ensisijainen. Käsinarvo on tämän käynnistyksen täydennys:
 * sitä ei lähetetä anturidatana eikä se kuulu trendiin. Projektin omat
 * käsinpisteet tulevat webistä.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManualPointDialog(
    label: String,
    unit: String,
    shownValue: String?,
    manualKey: ManualSensorKey?,
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (ManualSensorKey, Double?) -> Unit,
) {
    var text by remember(label, initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (shownValue != null) {
                    Text(
                        "Nyt näkyvä lukema: $shownValue ${unit.ifBlank { "" }}".trim(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.Text,
                    )
                } else {
                    Text(
                        "Odottaa anturia",
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.TextMuted,
                    )
                }
                if (manualKey == null) {
                    Text(
                        "Tämä piste tulee mittarilta tai web-projektin käsinarvoista. " +
                            WEB_EDIT_HINT + ".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.TextMuted,
                    )
                } else {
                    Text(
                        "Käsinarvo täydentää vain puuttuvan anturin. Anturin lukema voittaa. " +
                            "Poisto palauttaa mittaukseen. Arvoa ei lähetetä anturidatana. " +
                            "Jos projekti on valittu, arvo tallentuu samaan paikkaan kuin webissä ja PC:llä.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.TextMuted,
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(manualKey.unit.ifBlank { "Arvo" }) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            if (manualKey != null) {
                TextButton(
                    onClick = {
                        val parsed = text.trim().replace(',', '.').toDoubleOrNull()
                        onSave(manualKey, if (text.isBlank()) null else parsed)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Tallenna käsinarvo")
                }
            } else {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Sulje")
                }
            }
        },
        dismissButton = {
            if (manualKey != null) {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    if (initialText.isNotBlank()) {
                        TextButton(
                            onClick = {
                                onSave(manualKey, null)
                                onDismiss()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Poista käsinarvo")
                        }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Peruuta")
                    }
                }
            }
        },
    )
}

/**
 * Tulosten ja arvion valitsin.
 */
@Composable
fun SegmentStrip(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(R1Colors.BgSubtle)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Text(
                label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (active) R1Colors.PrimaryText else R1Colors.TextMuted,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .background(if (active) R1Colors.BgSurface else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 8.dp, vertical = 14.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
