package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.data.R1Project
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

/** Tiiveys- ja tyhjiöintikokeen oma arvio, ei kylmäpiirin suorituslaskentaa. */
object PressureTest {
    const val ATMOSPHERE_BAR = 1.01325
    const val MAX_DROP_BAR_PER_HOUR = 0.5
    const val MIN_DURATION_SECONDS = 300
    const val TARGET_VACUUM_MBAR = 1.0
    const val HOLD_SECONDS = 60
    const val MOISTURE_MBAR = 50.0

    val TEMP_KEYS = listOf("t_suction_c", "t_discharge_c", "t_expansion_out_c", "t_liquid_c")
    val TEMP_DEFAULT_LABELS = mapOf(
        "t_suction_c" to "Imuputki",
        "t_discharge_c" to "Kuumakaasu",
        "t_expansion_out_c" to "Paisuntaventtiilin jälkeen",
        "t_liquid_c" to "Nestelinja",
    )

    enum class Kind { Tightness, Vacuum }
    enum class Verdict { Pass, Fail, Incomplete, Moisture }

    data class Channels(val low: Boolean, val high: Boolean)
    data class ChannelBaseline(val pressure: Double?, val temperature: Double?, val at: String?)
    data class Baseline(
        val low: ChannelBaseline?,
        val high: ChannelBaseline?,
        val at: String?,
        val temperature: Double?,
    )
    data class Sample(
        val tMillis: Long,
        val pLowBarG: Double? = null,
        val pHighBarG: Double? = null,
        val vacuumMbar: Double? = null,
        val tSuctionC: Double? = null,
        val tDischargeC: Double? = null,
        val tExpansionOutC: Double? = null,
        val tLiquidC: Double? = null,
    )
    data class ChannelResult(
        val channel: String,
        val label: String,
        val currentBarG: Double?,
        val startBarG: Double?,
        val deviationBar: Double?,
        val rateBarPerHour: Double?,
        val verdict: Verdict,
    )
    data class Result(
        val verdict: Verdict,
        val label: String,
        val summary: String,
        val notes: List<String>,
        val durationSeconds: Double?,
        val channels: List<ChannelResult> = emptyList(),
    )

    fun kindOf(project: R1Project?): Kind? = when (project?.projectKind) {
        "tightness" -> Kind.Tightness
        "vacuum" -> Kind.Vacuum
        else -> null
    }

    fun isTestProject(project: R1Project?): Boolean = kindOf(project) != null

    fun channelsOf(project: R1Project?): Channels {
        val obj = project?.testPressureChannels ?: return Channels(low = true, high = false)
        val low = obj["low"]?.jsonPrimitive?.booleanOrNull ?: true
        val high = obj["high"]?.jsonPrimitive?.booleanOrNull ?: false
        return if (!low && !high) Channels(low = true, high = false) else Channels(low, high)
    }

    fun labelsOf(project: R1Project?): Map<String, String> {
        val obj = project?.testSensorLabels ?: return emptyMap()
        return TEMP_KEYS.mapNotNull { key ->
            obj[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { key to it }
        }.toMap()
    }

    fun labelFor(key: String, labels: Map<String, String>): String =
        labels[key]?.trim()?.takeIf { it.isNotEmpty() } ?: TEMP_DEFAULT_LABELS[key] ?: key

    fun parseBaseline(value: JsonObject?): Baseline? {
        if (value == null) return null
        val nestedLow = channelBaseline(value["low"])
        val legacy = if (nestedLow == null && (value["pressure"] != null || value["at"] != null)) {
            ChannelBaseline(number(value["pressure"]), number(value["temperature"]), text(value["at"]))
        } else {
            nestedLow
        }
        val high = channelBaseline(value["high"])
        val at = legacy?.at ?: high?.at ?: text(value["at"])
        if (legacy == null && high == null && at == null) return null
        return Baseline(legacy, high, at, number(value["temperature"]))
    }

    fun durationSeconds(baseline: Baseline?, endMs: Long): Double? {
        val startIso = baseline?.low?.at ?: baseline?.high?.at ?: baseline?.at ?: return null
        val start = parseTime(startIso) ?: return null
        return ((endMs - start) / 1000.0).coerceAtLeast(0.0)
    }

    fun vacuumMbarFromGauge(vacuumBarG: Double?): Double? =
        vacuumBarG?.let { (it + ATMOSPHERE_BAR) * 1000.0 }

    fun meanTemperature(sample: Sample): Double? {
        val values = listOfNotNull(sample.tSuctionC, sample.tDischargeC, sample.tExpansionOutC, sample.tLiquidC)
        if (values.isEmpty()) return null
        return values.average()
    }

    fun verdictLabel(kind: Kind, verdict: Verdict): String = when (kind) {
        Kind.Vacuum -> when (verdict) {
            Verdict.Pass -> "Pitää"
            Verdict.Fail -> "Vuoto"
            Verdict.Moisture -> "Kosteus"
            Verdict.Incomplete -> "Ei vielä arvioitavissa"
        }
        Kind.Tightness -> when (verdict) {
            Verdict.Pass -> "Tiivis"
            Verdict.Fail -> "Ei tiivis"
            else -> "Ei vielä arvioitavissa"
        }
    }

    fun evaluate(
        kind: Kind,
        samples: List<Sample>,
        baseline: Baseline?,
        channels: Channels,
        nowMs: Long = samples.lastOrNull()?.tMillis ?: System.currentTimeMillis(),
    ): Result {
        val duration = durationSeconds(baseline, nowMs)
        return if (kind == Kind.Vacuum) evaluateVacuum(samples, baseline, duration)
        else evaluateTightness(samples, baseline, channels, duration)
    }

    private fun evaluateTightness(
        samples: List<Sample>,
        baseline: Baseline?,
        channels: Channels,
        duration: Double?,
    ): Result {
        val startMs = parseTime(baseline?.low?.at ?: baseline?.high?.at ?: baseline?.at)
        val series = if (startMs == null) samples else samples.filter { it.tMillis >= startMs }.ifEmpty { samples }
        val selected = buildList {
            if (channels.low) add("low")
            if (channels.high) add("high")
        }
        val results = selected.map { channel ->
            evaluateChannel(channel, series, if (channel == "low") baseline?.low else baseline?.high, duration)
        }
        val notes = mutableListOf<String>()
        val temps = series.mapNotNull { meanTemperature(it) }
        if (temps.size >= 2 && abs(temps.last() - temps.first()) >= 1.0) {
            notes += "Lämpötila muuttui ${format(temps.last() - temps.first())} K – pudotus on lämpötilakorjattu."
        }
        if (duration != null && duration < MIN_DURATION_SECONDS) {
            notes += "Mittaus kesti vain ${format(duration, 0)} s, luotettava arvio vaatii vähintään $MIN_DURATION_SECONDS s."
        }
        val verdict = when {
            results.any { it.verdict == Verdict.Fail } -> Verdict.Fail
            results.isEmpty() || results.any { it.verdict == Verdict.Incomplete } -> Verdict.Incomplete
            else -> Verdict.Pass
        }
        val rateText = results.mapNotNull { item ->
            item.rateBarPerHour?.let { "${item.label} ${format(it * 1000, 1)} mbar/h" }
        }.joinToString(", ")
        val summary = when (verdict) {
            Verdict.Pass -> "Tiiveyskoe hyväksyttävissä${if (rateText.isNotEmpty()) ": pudotus $rateText" else ""} (raja ${format(MAX_DROP_BAR_PER_HOUR * 1000, 0)} mbar/h)."
            Verdict.Fail -> "Tiiveyskoe ei hyväksy: pudotus ylittää rajan ${format(MAX_DROP_BAR_PER_HOUR * 1000, 0)} mbar/h${if (rateText.isNotEmpty()) " ($rateText)" else ""}."
            else -> if (duration == null) "Aloita tallennus, jotta tiiveyskoe voidaan arvioida."
            else "Tiiveyskoetta ei voitu vielä arvioida (${format(duration, 0)} s)."
        }
        return Result(verdict, verdictLabel(Kind.Tightness, verdict), summary, notes, duration, results)
    }

    private fun evaluateChannel(
        channel: String,
        series: List<Sample>,
        start: ChannelBaseline?,
        duration: Double?,
    ): ChannelResult {
        val label = if (channel == "low") "Matalapaine" else "Korkeapaine"
        val current = series.lastOrNull()?.let { if (channel == "low") it.pLowBarG else it.pHighBarG }
        val startBarG = start?.pressure ?: series.firstOrNull()?.let { if (channel == "low") it.pLowBarG else it.pHighBarG }
        val deviation = if (current != null && startBarG != null) current - startBarG else null
        if (startBarG == null || current == null || duration == null || series.size < 2) {
            return ChannelResult(channel, label, current, startBarG, deviation, null, Verdict.Incomplete)
        }
        val temps = series.mapNotNull { meanTemperature(it) }
        val startAbs = startBarG + ATMOSPHERE_BAR
        val endAbs = current + ATMOSPHERE_BAR
        val corrected = if (temps.size >= 2) endAbs * ((temps.first() + 273.15) / (temps.last() + 273.15)) else endAbs
        val hours = duration / 3600.0
        val rate = if (hours > 0) (startAbs - corrected) / hours else 0.0
        val verdict = when {
            duration < MIN_DURATION_SECONDS -> Verdict.Incomplete
            rate > MAX_DROP_BAR_PER_HOUR -> Verdict.Fail
            else -> Verdict.Pass
        }
        return ChannelResult(channel, label, current, startBarG, current - startBarG, rate, verdict)
    }

    private fun evaluateVacuum(samples: List<Sample>, baseline: Baseline?, duration: Double?): Result {
        val startMs = parseTime(baseline?.low?.at ?: baseline?.at)
        val series = (if (startMs == null) samples else samples.filter { it.tMillis >= startMs }.ifEmpty { samples })
            .mapNotNull { sample -> sample.vacuumMbar?.let { sample.tMillis to it } }
        if (series.isEmpty()) {
            return Result(
                Verdict.Incomplete,
                verdictLabel(Kind.Vacuum, Verdict.Incomplete),
                "Ei käyttökelpoisia alipainemittauksia. Tarkista, että Teston alipainemittari on yhdistetty.",
                emptyList(),
                duration,
            )
        }
        val start = series.first().second
        val current = series.last().second
        val lowest = series.minOf { it.second }
        val notes = mutableListOf<String>()
        val reachedIndex = series.indexOfFirst { it.second <= TARGET_VACUUM_MBAR }
        if (reachedIndex < 0) {
            val verdict = if (lowest > MOISTURE_MBAR) Verdict.Moisture else Verdict.Fail
            if (lowest > MOISTURE_MBAR) {
                notes += "Tyhjennys jäi yli ${MOISTURE_MBAR.toInt()} mbar tasolle – järjestelmässä on ilmaa tai kosteutta."
            }
            return Result(
                verdict,
                verdictLabel(Kind.Vacuum, verdict),
                "Tyhjennystavoitetta (${format(TARGET_VACUUM_MBAR, 0)} mbar) ei saavutettu – syvin tyhjennys ${format(lowest)} mbar.",
                notes,
                duration,
            )
        }
        val reachedAt = series[reachedIndex].first
        var holdSec = 0.0
        for (index in reachedIndex until series.size) {
            if (series[index].second > TARGET_VACUUM_MBAR) break
            holdSec = (series[index].first - reachedAt) / 1000.0
        }
        val afterHold = series.last().second
        val rose = afterHold > lowest * 1.05 + 0.5
        if (rose) notes += "Paine nousi tyhjennyksen aikana (${format(lowest)} → ${format(afterHold)} mbar) – tarkista vuodot ja kuivuus."
        if (holdSec < HOLD_SECONDS) {
            notes += "Tavoitetaso saavutettiin, mutta sitä ei pidetty tarpeeksi (${format(holdSec, 0)} s / $HOLD_SECONDS s)."
            val verdict = if (rose) Verdict.Fail else Verdict.Incomplete
            val summary = if (rose) {
                "Alipaine ei pysynyt: paine nousi ${format(lowest)} → ${format(afterHold)} mbar."
            } else {
                "Tavoitetaso saavutettiin, mutta pidätys on kesken (${format(holdSec, 0)} s / $HOLD_SECONDS s)."
            }
            return Result(verdict, verdictLabel(Kind.Vacuum, verdict), summary, notes, duration)
        }
        if (rose) {
            return Result(
                Verdict.Fail,
                verdictLabel(Kind.Vacuum, Verdict.Fail),
                "Alipaine ei pysynyt: paine nousi ${format(lowest)} → ${format(afterHold)} mbar.",
                notes,
                duration,
            )
        }
        return Result(
            Verdict.Pass,
            verdictLabel(Kind.Vacuum, Verdict.Pass),
            "Tyhjennys pitää: ${format(lowest)} mbar pidätetty ${format(holdSec, 0)} s. Nykyinen ${format(current)} mbar, lähtö ${format(start)} mbar.",
            notes,
            duration,
        )
    }

    fun buildBaseline(
        kind: Kind,
        channels: Channels,
        at: String,
        pLowBarG: Double?,
        pHighBarG: Double?,
        vacuumMbar: Double?,
        temperature: Double?,
    ): JsonObject = buildJsonObject {
        put("at", at)
        if (temperature != null) put("temperature", temperature)
        if (kind == Kind.Vacuum || channels.low) {
            putJsonObject("low") {
                val pressure = if (kind == Kind.Vacuum) vacuumMbar else pLowBarG
                if (pressure != null) put("pressure", pressure)
                if (temperature != null) put("temperature", temperature)
                put("at", at)
            }
        }
        if (kind == Kind.Tightness && channels.high) {
            putJsonObject("high") {
                if (pHighBarG != null) put("pressure", pHighBarG)
                if (temperature != null) put("temperature", temperature)
                put("at", at)
            }
        }
    }

    fun isComplete(baseline: Baseline?, kind: Kind, channels: Channels): Boolean {
        if (baseline == null) return false
        if (kind == Kind.Vacuum) return baseline.low?.pressure != null
        if (channels.low && baseline.low?.pressure == null) return false
        if (channels.high && baseline.high?.pressure == null) return false
        return true
    }

    fun mergeFirstReadings(
        existing: Baseline?,
        kind: Kind,
        channels: Channels,
        at: String,
        pLowBarG: Double?,
        pHighBarG: Double?,
        vacuumMbar: Double?,
        temperature: Double?,
    ): JsonObject {
        val startAt = existing?.at ?: at
        val mean = existing?.temperature ?: temperature
        val lowPressure = existing?.low?.pressure ?: if (kind == Kind.Vacuum) vacuumMbar else pLowBarG
        val highPressure = existing?.high?.pressure ?: pHighBarG
        return buildBaseline(
            kind = kind,
            channels = channels,
            at = startAt,
            pLowBarG = if (kind == Kind.Vacuum) null else lowPressure,
            pHighBarG = highPressure,
            vacuumMbar = if (kind == Kind.Vacuum) lowPressure else null,
            temperature = mean,
        )
    }

    fun samplesFromHistory(history: List<HistoryPoint>): List<Sample> = history.map { point ->
        Sample(
            tMillis = point.tMillis,
            pLowBarG = point.pLowBarG,
            pHighBarG = point.pHighBarG,
            vacuumMbar = vacuumMbarFromGauge(point.vacuumBarG),
            tSuctionC = point.tSuctionC,
            tDischargeC = point.tDischargeC,
            tExpansionOutC = point.tExpansionOutC,
            tLiquidC = point.tLiquidC,
        )
    }

    private fun channelBaseline(value: JsonElement?): ChannelBaseline? {
        val obj = value as? JsonObject ?: return null
        val pressure = number(obj["pressure"])
        val temperature = number(obj["temperature"])
        val at = text(obj["at"])
        if (pressure == null && temperature == null && at == null) return null
        return ChannelBaseline(pressure, temperature, at)
    }

    private fun number(value: JsonElement?): Double? =
        (value as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

    private fun text(value: JsonElement?): String? =
        (value as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun parseTime(value: String?): Long? = value?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

    private fun format(value: Double, digits: Int = 2): String =
        String.format(java.util.Locale.US, "%.${digits}f", value).replace('.', ',')
}
