package fi.remonttireitti.r1.ui.tiles

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.ui.WebCardShape
import fi.remonttireitti.r1.ui.isCompactHeight
import fi.remonttireitti.r1.ui.isCompactWidth
import fi.remonttireitti.r1.ui.theme.R1Colors
import kotlin.math.floor

private val TileGap = 12.dp
private val TileMinColumn = 200.dp
private val TileMinColumnCompact = 140.dp
private val TallMinHeight = 320.dp

/**
 * Ruudukko, joka asettelee ruudut koon mukaan (ei x/y-koordinaatteja).
 *
 * Sarakkeiden määrä tulee leveydestä. Muokkaustilassa jokaisen ruudun
 * yläpuolelle tulee työkalurivi: siirto, koko, väri ja poisto.
 *
 * @param layout näkymän ruudut
 * @param editing onko muokkaustila päällä
 * @param onLayoutChange muokattu näkymä
 * @param content yhden ruudun sisältö
 */
@Composable
fun TileGrid(
    layout: ProjectLayout,
    editing: Boolean,
    onLayoutChange: (ProjectLayout) -> Unit,
    content: @Composable (TileConfig) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // Puhelimella (compact) pienet ruudut menevät kahteen sarakkeeseen.
        val minColumn = if (isCompactWidth()) TileMinColumnCompact else TileMinColumn
        val columns = floor((maxWidth + TileGap) / (minColumn + TileGap)).toInt().coerceIn(1, 4)
        Column(verticalArrangement = Arrangement.spacedBy(TileGap)) {
            TileLayouts.rows(layout.tiles, columns).forEach { row ->
                if (row.size == 1 && row[0].size == TileSize.Wide) {
                    TileFrame(row[0], editing, layout, onLayoutChange, Modifier.fillMaxWidth(), content)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        row.forEach { tile ->
                            TileFrame(tile, editing, layout, onLayoutChange, Modifier.weight(1f), content)
                        }
                        repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TileFrame(
    tile: TileConfig,
    editing: Boolean,
    layout: ProjectLayout,
    onLayoutChange: (ProjectLayout) -> Unit,
    modifier: Modifier,
    content: @Composable (TileConfig) -> Unit,
) {
    val accent = tile.color.argb?.let { Color(it) }
    var frame = modifier
    if (tile.size == TileSize.Tall) {
        val minH = if (isCompactHeight()) 180.dp else TallMinHeight
        frame = frame.heightIn(min = minH)
    }
    if (accent != null) frame = frame.border(2.dp, accent, WebCardShape)
    if (editing) frame = frame.border(1.dp, R1Colors.Primary, WebCardShape).padding(6.dp)
    Column(modifier = frame) {
        if (editing) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (tile.type == TileType.Value) TileLayouts.sourceLabel(tile.source) else tile.type.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = R1Colors.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    EditAction("◀") { onLayoutChange(TileLayouts.move(layout, tile.id, -1)) }
                    EditAction("▶") { onLayoutChange(TileLayouts.move(layout, tile.id, 1)) }
                    EditAction(tile.size.label) { onLayoutChange(TileLayouts.cycleSize(layout, tile.id)) }
                    EditAction(tile.color.label) { onLayoutChange(TileLayouts.cycleColor(layout, tile.id)) }
                    EditAction("✕") { onLayoutChange(TileLayouts.remove(layout, tile.id)) }
                }
            }
        }
        content(tile)
    }
}

@Composable
private fun EditAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = R1Colors.PrimaryText,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    )
}

/**
 * Muokkaustilan yläpalkki: lisää ruutu, palauta oletus ja valmis.
 * Normaalitilassa vain "Muokkaa näkymää" -painike.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileEditBar(
    editing: Boolean,
    onToggle: () -> Unit,
    onAdd: (TileType, String?) -> Unit,
    onReset: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalArrangement = Arrangement.Center,
    ) {
        if (editing) {
            EditAction("+ Lisää ruutu") { adding = true }
            EditAction("Palauta oletus", onReset)
            EditAction("Valmis", onToggle)
        } else {
            EditAction("Muokkaa näkymää", onToggle)
        }
    }
    if (adding) {
        AddTileDialog(
            onDismiss = { adding = false },
            onAdd = { type, source -> adding = false; onAdd(type, source) },
        )
    }
}

@Composable
private fun AddTileDialog(onDismiss: () -> Unit, onAdd: (TileType, String?) -> Unit) {
    var pickingSource by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (pickingSource) "Valitse arvo" else "Lisää ruutu") },
        text = {
            Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (pickingSource) {
                    TileLayouts.valueSources().forEach { (key, label) ->
                        DialogRow(label) { onAdd(TileType.Value, key) }
                    }
                } else {
                    TileType.entries.filter { it != TileType.ManualInput }.forEach { type ->
                        DialogRow(type.label) {
                            if (type == TileType.Value) pickingSource = true else onAdd(type, null)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Peruuta") } },
    )
}

@Composable
private fun DialogRow(text: String, onClick: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = R1Colors.Text)
    }
}
