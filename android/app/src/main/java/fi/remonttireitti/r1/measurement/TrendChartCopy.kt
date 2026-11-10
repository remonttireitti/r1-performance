package fi.remonttireitti.r1.measurement

import java.util.Calendar
import java.util.Locale

/**
 * Kaavion pysty-akselin asteikko.
 *
 * Lasketaan samalla tavalla kuin bc-smartappin verkko-UI:ssa: arvojen
 * ääriarvojen ympärille annetaan marginaali, jotta yksittäinen arvo ei jää
 * kaavion alareunalle eikä yhden pisteen mittaus näyttäisi tyhjältä.
 *
 * @param min akselin alaraja
 * @param max akselin yläraja
 * @param span akselin korkeus
 */
data class TrendScale(
    val min: Double,
    val max: Double,
    val span: Double,
) {
    /**
     * Vaakaviivan arvo.
     *
     * @param index viivan indeksi 0..3 (0 = ylin, 3 = alin)
     */
    fun gridValue(index: Int): Double = max - span * index / GRIDLINES

    companion object {
        /** Vaakaviivojen määrä (yläraja, kaksi väliä, alaraja). */
        const val GRIDLINES = 3

        /**
         * Muodostaa asteikon arvoluettelosta.
         *
         * @param values kaavioon piirrettävät arvot
         */
        fun of(values: List<Double>): TrendScale {
            val rawMin = values.minOrNull() ?: 0.0
            val rawMax = values.maxOrNull() ?: 1.0
            val margin = if (rawMax - rawMin == 0.0) {
                maxOf(kotlin.math.abs(rawMax) * 0.05, 0.5)
            } else {
                (rawMax - rawMin) * 0.1
            }
            val min = rawMin - margin
            val max = rawMax + margin
            return TrendScale(min = min, max = max, span = (max - min).takeIf { it != 0.0 } ?: 1.0)
        }
    }
}

/**
 * Kaavion yhteiset tekstit ja muotoilut.
 *
 * Tekstit ovat samat kuin bc-smartappin verkko-UI:ssa, jotta molemmissa
 * näkymissä kaavio tulkitaan samalla tavalla.
 */
object TrendChartCopy {
    /** Kaavion otsikko. */
    const val TITLE = "Mittauksen trendi"

    /** Selite kaavion yläpuolella. */
    const val SUBTITLE =
        "Mittauksen aikana kerätyt pisteet. Sama näkymä kuin bc-smartappin verkko-UI:ssa."

    /** Selite kaavion alla. */
    const val EXPLANATION =
        "Mittauksen trendi näyttää valitun mittarin arvon mittausten edetessä. " +
            "Vaaka-akseli on aika, pysty-akseli arvo. Yksi piste on yksi mittaushetki. " +
            "Sama näkymä on R1 Mittari -sovelluksessa."

    /** Mittarin valinnan otsikko. */
    const val METRIC_LABEL = "Seurattava arvo"

    /** Tyhjä tila, kun mittauksesta ei ole pisteitä. */
    const val EMPTY = "Ei vielä mittauspisteitä - aloita mittaus"

    /** Tyhjä tila, kun valitulle mittarille ei ole arvoja. */
    const val EMPTY_FOR_METRIC = "Ei mittauspisteitä valitulle mittarille"

    /**
     * Muotoilee akselin arvon yhden desimaalin tarkkuudella.
     *
     * @param value arvo
     */
    fun formatAxisValue(value: Double): String =
        String.format(Locale.US, "%.1f", value)

    /**
     * Muotoilee kellonajan (HH:mm:ss) paikallisessa ajassa.
     *
     * Käytetään Calendar-luokkaa, jotta sama koodi toimii myös vanhalla
     * Androidilla (API 19), jossa java.time ei ole käytettävissä.
     *
     * @param millis ajankohta millisekunteina
     */
    fun formatClock(millis: Long): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = millis
        return String.format(
            Locale.US,
            "%02d:%02d:%02d",
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            calendar.get(Calendar.SECOND),
        )
    }

    /**
     * Selkäteksti: mittarin nimi, yksikkö ja pistemäärä.
     *
     * @param metric valittu mittari
     * @param pointCount piirrettyjen pisteiden määrä
     */
    fun legend(metric: TrendMetric, pointCount: Int): String {
        val name = if (metric.unit.isBlank()) metric.label else "${metric.label} (${metric.unit})"
        return "$name · $pointCount pistettä"
    }

    /**
     * Selkätekstiin liittyvä lähteiden määrä.
     *
     * Sovelluksen kaikki pisteet ovat laitteesta saatuja, joten lähteitä on
     * yksi. Lukumäärä on kaikkien mitatun pisteiden määrä, kuten
     * verkko-UI:ssa.
     *
     * @param pointCount kaikkien mittauspisteiden määrä
     */
    fun sourceCount(pointCount: Int): String = "Online anturi $pointCount"
}
