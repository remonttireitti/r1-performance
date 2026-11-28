package fi.remonttireitti.r1.ui.tiles

import fi.remonttireitti.r1.measurement.ProbeRole
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Mittausnäkymän ruututyyppi.
 *
 * Näkymä on järjestetty lista ruutuja (Molaplanin Dashboard → TileConfig
 * -periaate). Oletusnäkymän ruudut vastaavat aiemman etusivun osioita,
 * joten kaikki aiemmin näkyvä on edelleen näkyvissä.
 */
@Serializable
enum class TileType(val label: String) {
    /** Painemittarit (ympyrämittarit). */
    Gauges("Painemittarit"),

    /** Projektin mittauspisteet numeroina ja pihtitarkistus. */
    Readings("Mittauspisteet"),

    /** Valmiusrivi: projekti, Testo, sähkö ja pilvi. */
    Readiness("Valmius"),

    /** Käsinsyötön painike. */
    ManualInput("Käsinsyöttö"),

    /** Laskennan tulokset. */
    Results("Tulokset"),

    /** Yksittäinen arvo, esimerkiksi matalapaine tai COP. */
    Value("Yksittäinen arvo"),

    /** Trendikaavio. */
    Trend("Trendi"),

    /** Log p-h -kaavio. */
    LogPh("Log p-h -kaavio"),
}

/** Ruudun koko: tavallinen, koko rivin levyinen tai kaksinkertaisen korkea. */
@Serializable
enum class TileSize(val label: String) { Normal("Normaali"), Wide("Leveä"), Tall("Korkea") }

/** Ruudun korostusväri (reunaviiva). */
@Serializable
enum class TileColor(val label: String, val argb: Long?) {
    Default("Oletus", null),
    Blue("Sininen", 0xFF4FB0C6),
    Green("Vihreä", 0xFF7CC98B),
    Orange("Oranssi", 0xFFE08A4C),
    Red("Punainen", 0xFFD9534F),
}

/**
 * Yksi ruutu.
 *
 * @param id ruudun pysyvä tunniste
 * @param type ruututyyppi
 * @param source tietolähde: arvoruudussa [ProbeRole]-nimi tai [COP_SOURCE]
 * @param size koko
 * @param color korostusväri
 */
@Serializable
data class TileConfig(
    val id: String,
    val type: TileType,
    val source: String? = null,
    val size: TileSize = TileSize.Normal,
    val color: TileColor = TileColor.Default,
)

/**
 * Projektin mittausnäkymä: järjestetty lista ruutuja.
 *
 * Paikkoja ei tallenneta: ruudukko asettelee ruudut järjestyksen ja koon
 * mukaan.
 */
@Serializable
data class ProjectLayout(
    val version: Int = 1,
    val tiles: List<TileConfig>,
)

/** COP-arvoruudun tietolähde. */
const val COP_SOURCE = "cop"

/** Näkymän muokkaus, oletusnäkymä ja JSON-muunnos. */
object TileLayouts {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Oletusnäkymä: aiempi etusivu samassa järjestyksessä. */
    fun default(): ProjectLayout = ProjectLayout(
        tiles = listOf(
            TileConfig("gauges", TileType.Gauges, size = TileSize.Wide),
            TileConfig("readings", TileType.Readings, size = TileSize.Wide),
            TileConfig("readiness", TileType.Readiness, size = TileSize.Wide),
            TileConfig("results", TileType.Results, size = TileSize.Wide),
        ),
    )

    /** Arvoruutujen valittavat lähteet: anturiroolit ja COP. */
    fun valueSources(): List<Pair<String, String>> =
        ProbeRole.entries.filter { it != ProbeRole.None }.map { it.name to it.label } +
            (COP_SOURCE to "COP")

    /** Lähteen nimi käyttäjälle. */
    fun sourceLabel(source: String?): String =
        valueSources().firstOrNull { it.first == source }?.second ?: (source ?: "")

    fun encode(layout: ProjectLayout): String = json.encodeToString(layout)

    /** Lukee tallennetun näkymän; viallinen tai tyhjä tieto antaa oletusnäkymän. */
    fun decode(text: String?): ProjectLayout {
        if (text.isNullOrBlank()) return default()
        val loaded = runCatching { json.decodeFromString<ProjectLayout>(text) }.getOrNull()
        val tiles = loaded?.tiles?.filter { it.type != TileType.ManualInput }.orEmpty()
        if (tiles.isEmpty()) return default()
        return loaded!!.copy(tiles = tiles)
    }

    fun add(layout: ProjectLayout, type: TileType, source: String? = null): ProjectLayout {
        val size = when (type) {
            TileType.Value -> TileSize.Normal
            else -> TileSize.Wide
        }
        val id = "${type.name.lowercase()}-${System.currentTimeMillis().toString(36)}"
        return layout.copy(tiles = layout.tiles + TileConfig(id, type, source, size))
    }

    fun remove(layout: ProjectLayout, id: String): ProjectLayout =
        layout.copy(tiles = layout.tiles.filterNot { it.id == id })

    /** Siirtää ruutua [delta] paikkaa (negatiivinen = aiemmaksi). */
    fun move(layout: ProjectLayout, id: String, delta: Int): ProjectLayout {
        val list = layout.tiles.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return layout
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (to == from) return layout
        list.add(to, list.removeAt(from))
        return layout.copy(tiles = list)
    }

    /** Vaihtaa koon seuraavaan: normaali → leveä → korkea → normaali. */
    fun cycleSize(layout: ProjectLayout, id: String): ProjectLayout = update(layout, id) {
        it.copy(size = TileSize.entries[(it.size.ordinal + 1) % TileSize.entries.size])
    }

    fun cycleColor(layout: ProjectLayout, id: String): ProjectLayout = update(layout, id) {
        it.copy(color = TileColor.entries[(it.color.ordinal + 1) % TileColor.entries.size])
    }

    private fun update(layout: ProjectLayout, id: String, change: (TileConfig) -> TileConfig) =
        layout.copy(tiles = layout.tiles.map { if (it.id == id) change(it) else it })

    /**
     * Asettelee ruudut riveihin ilman koordinaatteja.
     *
     * Leveä ruutu vie oman rivinsä. Normaalit ja korkeat ruudut täyttävät
     * rivin järjestyksessä [columns] saraketta kerrallaan.
     */
    fun rows(tiles: List<TileConfig>, columns: Int): List<List<TileConfig>> {
        val cols = columns.coerceAtLeast(1)
        val rows = mutableListOf<List<TileConfig>>()
        var current = mutableListOf<TileConfig>()
        for (tile in tiles) {
            if (tile.size == TileSize.Wide) {
                if (current.isNotEmpty()) { rows += current; current = mutableListOf() }
                rows += listOf(tile)
            } else {
                current += tile
                if (current.size == cols) { rows += current; current = mutableListOf() }
            }
        }
        if (current.isNotEmpty()) rows += current
        return rows
    }
}
