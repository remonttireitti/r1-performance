package fi.remonttireitti.r1.measurement

import kotlin.math.abs

/**
 * Pihtien tarkistus Shelly- ja ESP32-mittarin vaiheista.
 *
 * Tämä on näyttöä varten. Se ei muuta lähetettävää payloadia eikä tehon
 * laskentaa. Vaiheiden luvut tulevat jo jäsennetyistä kentistä
 * (Shelly `a_`/`b_`/`c_`, ESP32 `u1`/`i1`/`p1`/`pf1` ja sama L2/L3).
 *
 * Rajat ovat samat kuin PC-sovelluksessa:
 *  - virta on seis, kun se on enintään 0,1 A (PC-testi "0,1 A pihti on seis")
 *  - vaihe kantaa kuormaa, kun virta ylittää 0,5 A tai pätöteho 50 W
 *    (`Measurement.ActivePhaseCurrentA` / `ActivePhasePowerW`)
 *
 * PC:n 20 %:n sääntö (`UnitRun`) kertoo, käykö kompressori nimellisvirtaan
 * nähden. Se ei ole vaihekohtainen pihtiraja, eikä sitä käytetä tässä.
 */

/** Vaihe kantaa kuormaa. Sama kuin PC:n `Measurement.ActivePhaseCurrentA`. */
const val ACTIVE_PHASE_CURRENT_A = 0.5

/** Vaihe kantaa kuormaa. Sama kuin PC:n `Measurement.ActivePhasePowerW`. */
const val ACTIVE_PHASE_POWER_W = 50.0

/** Pihti on seis. Sama kuin PC-testin 0,1 A. */
const val CLAMP_IDLE_CURRENT_A = 0.1

/** Kuormitetun vaiheen tehokertoimen alaraja. */
const val LOW_POWER_FACTOR = 0.5

const val CLAMP_OK = "Pihdit OK"
const val CLAMP_CHECK = "Tarkista pihdit"
const val CLAMP_REVERSED = "Pihti väärin päin tai väärä vaihe"
const val CLAMP_NO_CURRENT = "Ei virtaa – tarkista pihti"
const val CLAMP_LOW_PF = "Matala tehokerroin – tarkista että pihti ja jännite ovat samaa vaihetta"
const val CLAMP_NO_VOLTAGE = "Ei jännitettä"

/** Yhden vaiheen luvut ja sitä koskevat huomautukset. */
data class ClampPhase(
    val name: String,
    val currentA: Double,
    val voltageV: Double,
    val powerW: Double,
    val powerFactor: Double,
    /** Kuuluuko vaihe projektin syöttöön. 1-vaiheessa vain L1. */
    val inScope: Boolean,
    val warnings: List<String>,
)

/** Kolmen vaiheen tarkistus ja yhteenveto. */
data class ClampCheck(
    val phases: List<ClampPhase>,
    val ok: Boolean,
    val summary: String,
)

/**
 * Tarkistaa vaiheet.
 *
 * 1-vaiheisessa projektissa vain käytetty vaihe (L1) voi saada huomautuksen.
 * Muut vaiheet näytetään, mutta niitä ei varoiteta.
 *
 * @param electrical mittarin lukema
 * @param threePhase onko projekti 3-vaiheinen
 */
fun clampCheck(electrical: ThreePhaseElectrical, threePhase: Boolean): ClampCheck {
    val samples = listOf(
        phaseSample("L1", electrical.currentL1, electrical.voltageL1, electrical.powerL1Kw, electrical.powerFactorL1),
        phaseSample("L2", electrical.currentL2, electrical.voltageL2, electrical.powerL2Kw, electrical.powerFactorL2),
        phaseSample("L3", electrical.currentL3, electrical.voltageL3, electrical.powerL3Kw, electrical.powerFactorL3),
    )
    val scope = if (threePhase) setOf(0, 1, 2) else setOf(0)
    val phases = samples.mapIndexed { index, sample ->
        val inScope = index in scope
        ClampPhase(
            name = sample.name,
            currentA = sample.currentA,
            voltageV = sample.voltageV,
            powerW = sample.powerW,
            powerFactor = sample.powerFactor,
            inScope = inScope,
            warnings = if (inScope) {
                phaseWarnings(sample, samples, scope, index, threePhase)
            } else {
                emptyList()
            },
        )
    }
    val warnings = phases.flatMap { it.warnings }
    val distinct = warnings.distinct()
    val summary = when {
        warnings.isEmpty() -> CLAMP_OK
        distinct.size == 1 -> distinct.first()
        else -> CLAMP_CHECK
    }
    return ClampCheck(phases = phases, ok = warnings.isEmpty(), summary = summary)
}

private data class PhaseSample(
    val name: String,
    val currentA: Double,
    val voltageV: Double,
    val powerW: Double,
    val powerFactor: Double,
)

private fun phaseSample(
    name: String,
    currentA: Double,
    voltageV: Double,
    powerKw: Double,
    powerFactor: Double,
) = PhaseSample(
    name = name,
    currentA = currentA,
    voltageV = voltageV,
    powerW = powerKw * 1000.0,
    powerFactor = powerFactor,
)

/** Kantaa vaihe kuormaa: virta yli 0,5 A tai pätöteho yli 50 W. */
internal fun phaseCarriesLoad(currentA: Double, powerW: Double): Boolean =
    abs(currentA) > ACTIVE_PHASE_CURRENT_A || abs(powerW) > ACTIVE_PHASE_POWER_W

/** Onko virta pihdin seis-rajalla (enintään 0,1 A). */
internal fun phaseCurrentIdle(currentA: Double): Boolean =
    abs(currentA) <= CLAMP_IDLE_CURRENT_A

private fun phaseWarnings(
    sample: PhaseSample,
    all: List<PhaseSample>,
    scope: Set<Int>,
    index: Int,
    threePhase: Boolean,
): List<String> {
    val warnings = mutableListOf<String>()
    if (sample.voltageV <= 0.0) warnings += CLAMP_NO_VOLTAGE
    if (sample.powerW < 0.0 && phaseCarriesLoad(sample.currentA, sample.powerW)) {
        warnings += CLAMP_REVERSED
    }
    val othersLoaded = all.indices.any { other ->
        other != index && other in scope &&
            phaseCarriesLoad(all[other].currentA, all[other].powerW)
    }
    if (threePhase && phaseCurrentIdle(sample.currentA) && othersLoaded) {
        warnings += CLAMP_NO_CURRENT
    }
    val loaded = phaseCarriesLoad(sample.currentA, sample.powerW)
    if (loaded && sample.powerW >= 0.0 && sample.powerFactor < LOW_POWER_FACTOR) {
        warnings += CLAMP_LOW_PF
    }
    return warnings
}
