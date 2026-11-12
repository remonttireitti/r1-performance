package fi.remonttireitti.r1.compressor

import kotlinx.serialization.Serializable

/**
 * Kompressorin tiedot ja EN12900-kertoimet.
 *
 * EN12900 määrittelee suorituskykykertoimet höyrystymislämpötilän (te) ja
 * lauhdutuslämpötilän (tc) funktiona:
 *
 *   X = C1 + C2·te + C3·tc + C4·te² + C5·te·tc + C6·tc²
 *       + C7·te³ + C8·tc·te² + C9·te·tc² + C10·tc³
 *
 * Kertoimet on kolmea sarjaa: sähköteho (kW), jäähdytysteho (kW) ja
 * massavirta (kg/h). Kukin sarja on oma 10 kertoimen joukko.
 *
 * Jos kertoimia ei ole saatavilla, käytetään yleistilaa: käyttäjä syöttää
 * pyyhkäisytilavuuden ja massavirta arvioidaan volumetrisen hyötysuhteen
 * kautta.
 */
@Serializable
data class Compressor(
    val id: String,
    val manufacturer: String,
    val model: String,
    val refrigerant: String,
    /**
     * Kompressorin tyyppi: rotary, twin-rotary, scroll, reciprocating tai screw.
     *
     * Katalogi täyttää kentän aina. Paikallisesti syötetyssä kompressorissa
     * tyyppi voi puuttua, jolloin käytetään varovainen arvio.
     */
    val compressorType: String? = null,
    /** Pyyhkäisytilavuus (m3/h). */
    val displacementM3h: Double? = null,
    /** Nimellismassavirta (kg/h) standard oloissa. */
    val nominalMassFlowKgh: Double? = null,
    /** Nimellinen höyrystymislämpötila (C). */
    val ratedTeC: Double? = null,
    /** Nimellinen lauhdutuslämpötila (C). */
    val ratedTcC: Double? = null,
    /** EN12900-kertoimet: sähköteho (kW). */
    val powerCoefficients: List<Double>? = null,
    /** EN12900-kertoimet: jäähdytysteho (kW). */
    val capacityCoefficients: List<Double>? = null,
    /** EN12900-kertoimet: massavirta (kg/h). */
    val massFlowCoefficients: List<Double>? = null,
) {
    /** Onko kompressorilla valmistajan EN12900-kertoimet. */
    val hasEn12900: Boolean
        get() = !powerCoefficients.isNullOrEmpty() &&
            !capacityCoefficients.isNullOrEmpty() &&
            !massFlowCoefficients.isNullOrEmpty()

    /**
     * Volumetrinen hyötysuhde kompressorityypin mukaan.
     *
     * Sama jako kuin verkkosovelluksessa: scroll- ja rotaatiokoneille 0,90 ja
     * mäntä- ja ruuvikoneille 0,80. Jos tyyppiä ei tiedetä, käytetään
     * varovainen arvio.
     */
    val volumetricEfficiency: Double
        get() = volumetricEfficiencyFor(compressorType)

    val displayName: String get() = "$manufacturer $model"
}

/** Scroll- ja rotaatiokoneiden volumetrinen hyötysuhde. */
const val VOLUMETRIC_EFFICIENCY_SCROLL = 0.90

/** Mäntä- ja ruuvikoneiden volumetrinen hyötysuhde. */
const val VOLUMETRIC_EFFICIENCY_PISTON_SCREW = 0.80

/**
 * Varovainen arvio, kun kompressorityyppiä ei tiedetä.
 *
 * Pienempi arvo ei yliarvioi massavirtaa. Käyttäjältä kysytään tyyppi, jolloin
 * arvo voidaan korjata oikeaan luokkaan kuuluvaksi.
 */
const val VOLUMETRIC_EFFICIENCY_UNKNOWN = 0.72

/**
 * Volumetrinen hyötysuhde kompressorityypin mukaan.
 *
 * @param compressorType tyyppi (rotary, twin-rotary, scroll, reciprocating, screw)
 */
fun volumetricEfficiencyFor(compressorType: String?): Double = when (compressorType) {
    "rotary", "twin-rotary", "scroll" -> VOLUMETRIC_EFFICIENCY_SCROLL
    "reciprocating", "screw" -> VOLUMETRIC_EFFICIENCY_PISTON_SCREW
    else -> VOLUMETRIC_EFFICIENCY_UNKNOWN
}

@Serializable
data class CompressorListResponse(val compressors: List<Compressor> = emptyList())

/**
 * Danfossin 50 Hz:n nimellisnopeus (r/min).
 *
 * Käytetään, kun luettelossa on vain pyyhkäisytilavuus cm³/kierros:
 * iskutilavuusvirta = cm³/kierros × 2900 r/min × 60 min/h.
 */
const val COMPRESSOR_NOMINAL_RPM_50HZ = 2900.0

/**
 * EN12900-kertoimien arviointi.
 */
object En12900 {

    /**
     * Arvioi polynomin arvon.
     *
     * @param coefficients 10 kerrointa (C1..C10)
     * @param te höyrystymislämpötila (C)
     * @param tc lauhdutuslämpötila (C)
     */
    fun evaluate(coefficients: List<Double>, te: Double, tc: Double): Double? {
        if (coefficients.size < 10) return null
        val c = coefficients
        return c[0] +
            c[1] * te +
            c[2] * tc +
            c[3] * te * te +
            c[4] * te * tc +
            c[5] * tc * tc +
            c[6] * te * te * te +
            c[7] * tc * te * te +
            c[8] * te * tc * tc +
            c[9] * tc * tc * tc
    }
}
