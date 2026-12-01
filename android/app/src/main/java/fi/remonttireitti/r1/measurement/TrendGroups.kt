package fi.remonttireitti.r1.measurement

/**
 * Trendin mittausryhmä.
 *
 * Jaottelu on sama kuin bc-smartappin verkko-UI:ssa: kylmäaine, höyrystinpuoli,
 * lauhdutinpuoli, sähkö ja laskenta. Ryhmän sisällä mittarit jaetaan vielä
 * yksikön mukaan, jotta kaikkiin kaavioihin voi piirtää samalla asteikolla.
 *
 * @param id ryhmän tunnus (section + yksikkö)
 * @param title ryhmän suomenkielinen nimi
 */
enum class TrendSection(val id: String, val title: String) {
    /** Kylmäaineen paineet ja lämpötilat. */
    REFRIGERANT("refrigerant", "Kylmäaine"),

    /** Höyrystinpuolen lämpötilat. */
    EVAP("evap", "Höyrystinpuoli"),

    /** Lauhdutuspuolen lämpötilat. */
    COND("cond", "Lauhdutinpuoli"),

    /** ILP:n ulkoilman lämpötila. */
    AMBIENT("ambient", "Ulkoilma"),

    /** Sähkömittaukset. */
    ELECTRICAL("electrical", "Sähkö"),

    /** Lasketut arvot (tehot ja COP). */
    CALCULATED("calculated", "Laskenta"),
}

/** Yksi trendin piirrettävä piste. */
data class TrendPoint(
    /** Pisteen ajankohta millisekunteina. */
    val tMillis: Long,
    /** Pisteen arvo. */
    val value: Double,
)

/**
 * Yhden mittarin viiva trendin ryhmässä.
 *
 * @param metric mittari
 * @param points mittarin pisteet aikajärjestyksessä
 */
data class TrendSeries(
    /** Mittari. */
    val metric: TrendMetric,
    /** Mittarin pisteet. */
    val points: List<TrendPoint>,
) {
    /** Mittarin nimi yksikön kanssa (COP:lla ei yksikköä). */
    fun label(): String =
        if (metric.unit.isBlank()) metric.label else "${metric.label} (${metric.unit})"
}

/**
 * Yhden yksikön mittarit yhdessä kaaviossa.
 *
 * @param id ryhmän tunnus
 * @param title ryhmän nimi
 * @param unit ryhmän yksikkö (COP-ryhmällä tyhjä)
 * @param series ryhmän mittarit
 */
data class TrendGroup(
    /** Ryhmän tunnus. */
    val id: String,
    /** Ryhmän nimi. */
    val title: String,
    /** Ryhmän yksikkö. */
    val unit: String,
    /** Ryhmän mittarit. */
    val series: List<TrendSeries>,
) {
    /** Ryhmän otsikko: nimi ja yksikkö (COP-ryhmällä vain nimi). */
    fun heading(): String = if (unit.isBlank()) title else "$title ($unit)"

    /** Kaikkien ryhmän mittarien pisteet yhteensä. */
    fun allPoints(): List<TrendPoint> = series.flatMap { it.points }
}

/**
 * Trendi-ryhmien rakentaminen.
 *
 * Trendi näyttää automaattisesti kaikki mittarit, joissa on online-arvoja:
 * myös lasketut arvot (jäähdytysteho, lämpöteho, COP). Käsin syötetyt arvot
 * eivät kuulu trendiin, koska ne eivät muutu mittauksen aikana.
 */
object TrendGroups {

    /**
     * Viivojen värit (samat kuin bc-smartappin verkko-UI:ssa).
     *
     * Värit ovat heksakoodeja, jotta sama paletti toimii Compose- ja
     * vanhan View-version piirrossa.
     */
    val COLORS: List<String> = listOf(
        "#1d6f8f", "#b4531f", "#2f7d4f", "#8a4f9e", "#a8322f",
        "#0f6f6f", "#7a6a1f", "#3d6f8a", "#a03f6b", "#4a5f7a",
    )

    /**
     * Väri sarjan indeksin mukaan (värit kiertävät).
     *
     * @param index sarjan indeksi ryhmän sisällä
     */
    fun colorFor(index: Int): String = COLORS[index % COLORS.size]

    /**
     * Jakaa historian pisteet mittariryhmiin.
     *
     * @param history mittauksen historia (vanhin ensin)
     * @return ryhmät piirtojärjestyksessä
     */
    fun build(history: List<HistoryPoint>): List<TrendGroup> {
        if (history.isEmpty()) return emptyList()

        val groups = LinkedHashMap<String, TrendGroup>()
        val seriesByGroup = LinkedHashMap<String, MutableList<TrendSeries>>()

        for (metric in TrendMetric.entries) {
            val points = history.mapNotNull { point ->
                if (point.source == SOURCE_MANUAL) return@mapNotNull null
                metric.value(point)?.let { TrendPoint(point.tMillis, it) }
            }
            if (points.isEmpty()) continue

            val id = "${metric.section.id}|${metric.unit}"
            val series = seriesByGroup.getOrPut(id) { mutableListOf() }
            series.add(TrendSeries(metric, points))
            if (!groups.containsKey(id)) {
                groups[id] = TrendGroup(
                    id = id,
                    title = metric.section.title,
                    unit = metric.unit,
                    series = emptyList(),
                )
            }
        }

        return groups.map { (id, group) ->
            group.copy(series = seriesByGroup.getValue(id))
        }
    }

    /** Käsin syötetyn arvon lähdetunnus. */
    const val SOURCE_MANUAL = "manual"

    /** Laitteesta saadun arvon lähdetunnus. */
    const val SOURCE_DEVICE = "device"
}
