package fi.remonttireitti.r1.measurement

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale

/**
 * Yhdistetyn trendikaavion yksi mittari.
 *
 * Kaavio on sama kuin bc-smartappin verkko-UI:ssa: kaikki mittarit ovat
 * samassa kaaviossa, kukin omalla värillään ja omalla pystyskaalallaan.
 *
 * @param key mittarin avain
 * @param label mittarin nimi
 * @param unit mittarin yksikkö
 * @param section mittausryhmä
 * @param color viivan väri
 * @param points mittarin pisteet aikajärjestyksessä
 * @param last viimeisin arvo
 * @param min pienin arvo
 * @param max suurin arvo
 */
data class TrendCombinedSeries(
    /** Mittarin avain. */
    val key: String,
    /** Mittarin nimi. */
    val label: String,
    /** Mittarin yksikkö. */
    val unit: String,
    /** Mittausryhmä. */
    val section: TrendSection,
    /** Viivan väri heksakoodina. */
    val color: String,
    /** Mittarin pisteet aikajärjestyksessä. */
    val points: List<TrendPoint>,
    /** Viimeisin arvo mittaripalkkia varten. */
    val last: Double?,
    /** Pienin arvo. */
    val min: Double,
    /** Suurin arvo. */
    val max: Double,
)

/**
 * Yhdistetyn trendikaavion logiikka.
 *
 * Logiikka on kopioitu bc-smartappin verkko-UI:n r1Trend-moduulista, jotta
 * kaaviot tulkitaan samalla tavalla molemmissa sovelluksissa.
 */
object TrendCombined {

    /** Viivojen värit (samat kuin verkko-UI:ssa). */
    val COLORS: List<String> = TrendGroups.COLORS

    /**
     * Kerää historian pisteistä yhdistetyn kaavion mittarit.
     *
     * Käsin syötetyt arvot eivät kuulu trendiin, koska ne eivät muutu
     * mittauksen aikana.
     *
     * @param history mittauksen historia (vanhin ensin)
     * @return mittarit piirtojärjestyksessä
     */
    fun build(history: List<HistoryPoint>): List<TrendCombinedSeries> {
        if (history.isEmpty()) return emptyList()

        val result = mutableListOf<TrendCombinedSeries>()
        for (metric in TrendMetric.entries) {
            val points = history.mapNotNull { point ->
                if (point.source == TrendGroups.SOURCE_MANUAL) return@mapNotNull null
                metric.value(point)?.let { TrendPoint(point.tMillis, it) }
            }
            if (points.isEmpty()) continue

            val values = points.map { it.value }
            result += TrendCombinedSeries(
                key = metric.key,
                label = metric.label,
                unit = metric.unit,
                section = metric.section,
                color = COLORS[result.size % COLORS.size],
                points = points,
                last = values.last(),
                min = values.min(),
                max = values.max(),
            )
        }
        val vacuumPoints = history.mapNotNull { point ->
            if (point.source == TrendGroups.SOURCE_MANUAL) return@mapNotNull null
            point.vacuumBarG?.let { TrendPoint(point.tMillis, (it + 1.01325) * 1000.0) }
        }
        if (vacuumPoints.isNotEmpty()) {
            val values = vacuumPoints.map { it.value }
            result += TrendCombinedSeries(
                key = "vacuum_mbar",
                label = "Alipaine (Testo)",
                unit = "mbar",
                section = TrendSection.REFRIGERANT,
                color = COLORS[result.size % COLORS.size],
                points = vacuumPoints,
                last = values.last(),
                min = values.min(),
                max = values.max(),
            )
        }
        return result
    }

    /**
     * Mittarin oma skaalaus: pieni vaihtelu näkyy myös pystysuunnassa.
     *
     * @param values mittarin arvot
     */
    fun scale(values: List<Double>): TrendScale = TrendScale.of(values)

    /**
     * Jakaa viivan katkoihin, jos mittauksessa on pitkä aukko.
     *
     * Tyypillinen näyteväli on laitepisteiden mediaani, yöaukkoja ei lasketa
     * mukaan. Viiva katkeaa, jos väli on yli kolme kertaa tyypillinen väli.
     *
     * @param points mittarin pisteet
     */
    fun segments(points: List<TrendPoint>): List<List<TrendPoint>> {
        if (points.isEmpty()) return emptyList()
        val deltas = mutableListOf<Long>()
        for (index in 1 until points.size) {
            val delta = points[index].tMillis - points[index - 1].tMillis
            if (delta > 0 && delta < 120_000L) deltas += delta
        }
        val gapMs = if (deltas.size < 2) {
            6_000L
        } else {
            deltas.sort()
            maxOf(3L * deltas[deltas.size / 2], 4_000L)
        }

        val lines = mutableListOf<List<TrendPoint>>()
        var current = mutableListOf<TrendPoint>()
        for (point in points) {
            val previous = current.lastOrNull()
            if (previous != null && point.tMillis - previous.tMillis > gapMs) {
                if (current.isNotEmpty()) lines += current
                current = mutableListOf(point)
            } else {
                current += point
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }

    /**
     * Luettavat aikaleimat ikkunan pituuden mukaan.
     *
     * @param start ikkunan alku millisekunteina
     * @param end ikkunan loppu millisekunteina
     */
    fun ticks(start: Long, end: Long): List<Long> {
        val span = maxOf(end - start, 1L)
        val steps = listOf(
            30_000L, 60_000L, 120_000L, 300_000L, 600_000L, 900_000L,
            1_800_000L, 3_600_000L, 7_200_000L, 21_600_000L, 86_400_000L,
        )
        val step = steps.find { span / it <= 6 } ?: 86_400_000L
        val first = ((start + step - 1) / step) * step
        val ticks = mutableListOf<Long>()
        var time = first
        while (time <= end) {
            ticks += time
            time += step
        }
        if (ticks.isEmpty()) ticks += start
        return ticks
    }

    /**
     * Aikaleiman teksti: sama logiikka kuin verkko-UI:ssa.
     *
     * @param time ajankohta millisekunteina
     * @param span ikkunan pituus millisekunteina
     */
    fun tickLabel(time: Long, span: Long): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = time
        return when {
            span < 2 * 3_600_000L -> String.format(
                Locale.US,
                "%02d:%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                calendar.get(Calendar.SECOND),
            )
            span < 36 * 3_600_000L -> String.format(
                Locale.US,
                "%02d.%02d %02d:%02d",
                calendar.get(Calendar.DAY_OF_MONTH),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
            )
            else -> String.format(
                Locale.US,
                "%02d.%02d",
                calendar.get(Calendar.DAY_OF_MONTH),
                calendar.get(Calendar.MONTH) + 1,
            )
        }
    }

    /**
     * Mittaripalkin arvo: suomalainen desimaali, ei turhaa nollaa.
     *
     * @param value arvo
     */
    fun valueText(value: Double?): String {
        if (value == null || !value.isFinite()) return "—"
        val symbols = DecimalFormatSymbols(Locale("fi", "FI"))
        val format = DecimalFormat("0.##", symbols)
        return format.format(value)
    }
}
