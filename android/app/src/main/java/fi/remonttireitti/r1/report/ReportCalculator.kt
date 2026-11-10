package fi.remonttireitti.r1.report

import kotlin.math.abs

/**
 * Palveluraporttien laskenta.
 *
 * ## Tyhjennys
 *
 * Tyhjennyksessä mitataan absoluuttipaineen laskua kohti nollaa.
 * Tavoitetaso on määritettävissä (oletus 1 mbar ≈ 0,75 Torr) ja sen on
 * säilyttävä mittauksen loppuun asti, jotta johto voidaan varmistaa.
 *
 * ## Tiiveyskoe
 *
 * Tiiveyskoeessa piilotetaan järjestelmä typellä ja seurataan paineen
 * pudotusta. Pudotusnopeus lasketaan baareina/tunti ja sitä verrataan
 * sallittuun rajan. Lämpötilan muutos korjataan ihanteellisen kaasun
 * mukaan, jotta lämpötilan aiheuttama paineen muutos ei vääristä
 * tulosta.
 */
object ReportCalculator {

    /** 1 bar = 1000 mbar. */
    const val MBAR_PER_BAR = 1000.0

    /** 1 mbar ≈ 750 µmHg. */
    const val MICRONHG_PER_MBAR = 750.0617

    /**
     * Arvioi mittauksen.
     *
     * @param kind raportin tyyppi
     * @param points mittauspisteet
     * @param config rajat ja tiedot
     */
    fun evaluate(
        kind: ReportKind,
        points: List<ReportPoint>,
        config: ReportConfig,
    ): ReportResult = when (kind) {
        ReportKind.Evacuation -> evaluateEvacuation(points, config)
        ReportKind.LeakTest -> evaluateLeakTest(points, config)
    }

    /**
     * Tyhjennysraportin arviointi.
     *
     * @param points mittauspisteet
     * @param config tavoitetaso ja pidätysaika
     */
    fun evaluateEvacuation(points: List<ReportPoint>, config: ReportConfig): ReportResult {
        val series = absoluteSeries(points, config)
        if (series.isEmpty()) {
            return ReportResult(
                verdict = Verdict.Incomplete,
                summary = "Ei käyttökelpoisia painemittauksia",
                notes = listOf("Tarkista, että alipainemittari on yhdistetty ja roolitetty."),
            )
        }

        val startAbs = series.first().second
        val endAbs = series.last().second
        val minAbs = series.minOf { it.second }
        val targetAbs = config.targetVacuumMbar / MBAR_PER_BAR

        val reachedIndex = series.indexOfFirst { it.second <= targetAbs }
        val durationSec = (series.last().first - series.first().first) / 1000.0

        val metrics = mutableListOf(
            Metric("Aloituspaine (abs)", startAbs * MBAR_PER_BAR, "mbar"),
            Metric("Syvin tyhjennys", minAbs * MBAR_PER_BAR, "mbar"),
            Metric("Lopputpaine (abs)", endAbs * MBAR_PER_BAR, "mbar"),
            Metric("Tavoitetaso", config.targetVacuumMbar, "mbar"),
            Metric("Kesto", durationSec / 60.0, "min"),
        )

        if (reachedIndex < 0) {
            return ReportResult(
                verdict = Verdict.Fail,
                summary = "Tyhjennystavoitetta (${config.targetVacuumMbar} mbar) ei saavutettu - " +
                    "syvin tyhjennys ${format(minAbs * MBAR_PER_BAR)} mbar",
                metrics = metrics,
                notes = listOf("Tarkista vuodot, öljyn jäänti ja pumpun toiminta."),
            )
        }

        val reachedAt = series[reachedIndex].first
        val timeToTargetSec = (reachedAt - series.first().first) / 1000.0

        // Pidätysaika: tavoitetason alapuolella yhtäjaksoisesti kulunut aika.
        var holdSec = 0L
        for (index in reachedIndex until series.size) {
            if (series[index].second > targetAbs) break
            holdSec = series[index].first - reachedAt
        }

        metrics += Metric("Aika tavoitteeseen", timeToTargetSec, "s")
        metrics += Metric("Pidätysaika", holdSec / 1000.0, "s")
        metrics += Metric("Syvin tyhjennys (µmHg)", minAbs * MBAR_PER_BAR * MICRONHG_PER_MBAR, "µmHg")

        val notes = mutableListOf<String>()
        // Vuoto- tai kosteusmerkki: paine nousee tyhjennyksen jälkeen.
        val afterHold = series.drop(reachedIndex).lastOrNull()?.second ?: endAbs
        if (afterHold > minAbs * 1.05 + 0.0005) {
            notes += "Paine nousi tyhjennyksen aikana (${format(minAbs * MBAR_PER_BAR)} → " +
                "${format(afterHold * MBAR_PER_BAR)} mbar) - tarkista vuodot ja kuivuus."
        }
        if (minAbs * MBAR_PER_BAR > 50.0) {
            notes += "Tyhjennys jäi yli 50 mbar tasolle - järjestelmässä on ilmaa tai kosteutta."
        }

        val verdict = if (holdSec >= config.holdSeconds * 1000L) Verdict.Pass else Verdict.Incomplete
        val summary = if (verdict == Verdict.Pass) {
            "Tyhjennys on hyväksyttävissä: ${format(minAbs * MBAR_PER_BAR)} mbar " +
                "pidätetty ${holdSec / 1000} s"
        } else {
            "Tavoitetaso saavutettiin, mutta sitä ei pidetty tarpeeksi (${holdSec / 1000} s / " +
                "${config.holdSeconds} s)"
        }

        return ReportResult(verdict = verdict, summary = summary, metrics = metrics, notes = notes)
    }

    /**
     * Tiiveyskoeraportin arviointi.
     *
     * @param points mittauspisteet
     * @param config sallittu pudotus ja vähimmäiskesto
     */
    fun evaluateLeakTest(points: List<ReportPoint>, config: ReportConfig): ReportResult {
        val series = absoluteSeries(points, config)
        if (series.size < 2) {
            return ReportResult(
                verdict = Verdict.Incomplete,
                summary = "Liian vähän mittauspisteitä tiiveyskokeeseen",
                notes = listOf("Aloita tiiveyskoe ja varmista, että painemittari on yhdistetty."),
            )
        }

        val startAbs = series.first().second
        val endAbs = series.last().second
        val durationSec = (series.last().first - series.first().first) / 1000.0
        val dropBar = startAbs - endAbs

        // Lämpötilakorjaus: p_norm = p · (T0 / T), jossa T on kelviineissä.
        val startTemp = points.firstOrNull()?.temperatureC
        val endTemp = points.lastOrNull()?.temperatureC
        val correctedEndAbs = if (startTemp != null && endTemp != null) {
            endAbs * ((startTemp + 273.15) / (endTemp + 273.15))
        } else {
            endAbs
        }
        val correctedDrop = startAbs - correctedEndAbs

        val hours = durationSec / 3600.0
        val rateBarPerHour = if (hours > 0.0) correctedDrop / hours else 0.0

        val metrics = mutableListOf(
            Metric("Testipaine (abs)", startAbs, "bar"),
            Metric("Lopputpaine (abs)", endAbs, "bar"),
            Metric("Pudutus", correctedDrop, "bar"),
            Metric("Pudutusnopeus", rateBarPerHour * MBAR_PER_BAR, "mbar/h"),
            Metric("Sallittu pudotus", config.maxDropBarPerHour * MBAR_PER_BAR, "mbar/h"),
            Metric("Kesto", durationSec / 60.0, "min"),
        )

        val notes = mutableListOf<String>()
        if (startTemp != null && endTemp != null && abs(endTemp - startTemp) >= 1.0) {
            notes += "Lämpötila muuttui ${format(endTemp - startTemp)} K - pudotus on " +
                "lämpötilakorjattu."
        }
        if (durationSec < config.minDurationSeconds) {
            notes += "Mittaus kesti vain ${format(durationSec)} s, luotettava arvio vaatii " +
                "vähintään ${config.minDurationSeconds} s."
        }

        val verdict = when {
            durationSec < config.minDurationSeconds -> Verdict.Incomplete
            rateBarPerHour > config.maxDropBarPerHour -> Verdict.Fail
            else -> Verdict.Pass
        }

        val summary = when (verdict) {
            Verdict.Pass ->
                "Tiiveyskoe hyväksyttävissä: pudotus ${format(rateBarPerHour * MBAR_PER_BAR)} mbar/h " +
                    "(raja ${config.maxDropBarPerHour * MBAR_PER_BAR} mbar/h)"
            Verdict.Fail ->
                "Tiiveyskoe ei hyväksy: pudotus ${format(rateBarPerHour * MBAR_PER_BAR)} mbar/h " +
                    "ylittää rajan ${config.maxDropBarPerHour * MBAR_PER_BAR} mbar/h"
            Verdict.Incomplete ->
                "Tiiveyskoetta ei voitu arvioida: mittaus liian lyhyt (${format(durationSec)} s)"
        }

        return ReportResult(verdict = verdict, summary = summary, metrics = metrics, notes = notes)
    }

    /**
     * Mittauspisteet absoluuttipaineina (bar).
     *
     * @param points mittauspisteet
     * @param config ilmanpaine gauge → absoluutti -muunnoksessa
     * @return aika (ms) ja absoluuttipaine (bar) -parit
     */
    fun absoluteSeries(
        points: List<ReportPoint>,
        config: ReportConfig,
    ): List<Pair<Long, Double>> = points.mapNotNull { point ->
        val abs = point.pressureBarAbs
            ?: point.pressureBarG?.let { it + config.atmosphereBar }
            ?: return@mapNotNull null
        point.tMillis to abs
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla. */
    private fun format(value: Double): String =
        String.format(java.util.Locale.US, "%.2f", value)
}
