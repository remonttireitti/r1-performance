package fi.remonttireitti.r1.testo

/**
 * Testo Smart -anturin mittauskanavan tyyppi.
 *
 * Testo Smart -sovellus lähettää jokaisen mittauskanavan omana avaimenaan
 * (esim. `Temperature`, `PressureT549i`, `Velocity`, `VolumeFlow`, `Humidity`).
 * Tyyppi päätellään kanavan nimestä, jotta **kaikki** Teston anturit
 * (lämpötila, paine, alipaine, ilman nopeus/virtaus, kosteus, teho) ovat
 * käytettävissä ilman ennalta määriteltyjä rajoituksia.
 */
enum class ChannelKind {
    /** Lämpötila (°C). */
    Temperature,

    /** Paine (bar). */
    Pressure,

    /** Ilman nopeus (m/s). */
    Velocity,

    /** Tilavirtaus (m³/h). */
    VolumeFlow,

    /** Suhteellinen kosteus (%). */
    Humidity,

    /** Kastepiste (°C). */
    DewPoint,

    /** Teho (W). */
    Power,

    /** Energia (Wh). */
    Energy,

    /** Virta (A). */
    Current,

    /** Tasavirtavirta (A) - DC-pihtimittari. */
    DirectCurrent,

    /** Tehokerroin (cos φ). */
    PowerFactor,

    /** Jännite (V). */
    Voltage,

    /** Akun tila (%) tai muu tuntematon kanava. */
    Unknown,
}

/**
 * Testo Smart -anturin yksi mittauskanava yhdenlukuisessa, SI-muodotetussa
 * muodossa.
 *
 * @param name kanavan nimi Testo Smart -sovelluksessa (esim. "Velocity")
 * @param raw alkuperäinen arvomerkinnät (esim. "0,03m/s")
 * @param kind kanavan tyyppi
 * @param value arvo SI-yksikössä; null jos arvo ei ollut luettavissa
 * @param unit SI-yksikkö (esim. "m/s", "bar", "°C")
 */
data class MeasuredChannel(
    val name: String,
    val raw: String,
    val kind: ChannelKind,
    val value: Double?,
    val unit: String,
) {
    /** Onko kanavassa luettava arvo. */
    val hasValue: Boolean get() = value != null

    /** Kanavan tyyppi on akutila (%). */
    val isBattery: Boolean get() = name.contains("Battery", ignoreCase = true)

    /**
     * Muotoilee arvon näytettäväksi.
     *
     * @param decimals desimaalien määrä
     */
    fun format(decimals: Int = 2): String {
        val v = value ?: return raw
        val text = String.format(java.util.Locale.US, "%.${decimals}f", v)
        return if (unit.isEmpty()) text else "$text $unit"
    }
}

/**
 * Yksikkökohtaiset muunnokset Testo Smart -arvoista SI-yksiköihin.
 *
 * Testo kirjoittaa yksikön arvon perään ilman väliä ja käyttää mm.
 * superscript-merkkejä (`m³/h`). Kaikki yksiköt normalisoidaan ensin, jotta
 * eri kirjoitustavat johtavat samaan lopputulokseen.
 */
object TestoUnits {

    /** 1 bar paineina (psi). */
    const val BAR_PER_PSI = 0.0689475729

    /** 1 bar paineina (µmHg). */
    const val BAR_PER_MICRONHG = 750061.68

    /** 1 bar paineina (Torr). */
    const val BAR_PER_TORR = 750.06168

    /** 1 m³/h tilavirtaus (l/min). */
    const val M3H_PER_LPM = 0.06

    /** 1 m³/h tilavirtaus (ft³/min). */
    const val M3H_PER_CFM = 1.69901082

    /**
     * Normalisoi yksikkömerkkinnän vertailukelpoiseen muotoon.
     *
     * "°C" -> "c", "m³/h" -> "m3/h", "µmHg" -> "umhg".
     */
    fun normalizeUnit(unit: String): String {
        val sb = StringBuilder(unit.length)
        for (ch in unit) {
            when (ch) {
                '³' -> sb.append("3")
                '²' -> sb.append("2")
                'µ', 'μ' -> sb.append('u')
                '°' -> Unit.appendTo(sb)   // °C -> c, °F -> f
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim().lowercase()
    }

    /** Palauttaa lämpötilan celsiuksina. */
    fun temperatureToC(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "c" -> value
        "f" -> (value - 32.0) * 5.0 / 9.0
        "k" -> value - 273.15
        else -> value
    }

    /** Palauttaa paineen baareina. */
    fun pressureToBar(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "bar" -> value
        "mbar" -> value / 1000.0
        "hpa" -> value / 1000.0
        "kpa" -> value / 100.0
        "pa" -> value / 100_000.0
        "psi" -> value * BAR_PER_PSI
        "umhg" -> value / BAR_PER_MICRONHG
        "torr", "mmhg" -> value / BAR_PER_TORR
        "inhg" -> value * 0.0336389
        else -> value
    }

    /** Palauttaa ilman nopeuden m/s. */
    fun velocityToMs(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "m/s" -> value
        "km/h" -> value / 3.6
        "ft/min" -> value * 0.00508
        "mph" -> value * 0.44704
        else -> value
    }

    /** Palauttaa tilavirtauden m³/h. */
    fun volumeFlowToM3h(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "m3/h" -> value
        "m3/s" -> value * 3600.0
        "m3/min" -> value * 60.0
        "l/min" -> value * M3H_PER_LPM
        "l/s" -> value * 3.6
        "cfm", "ft3/min" -> value * M3H_PER_CFM
        else -> value
    }

    /** Palauttaa tehon wateina. */
    fun powerToW(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "w" -> value
        "kw" -> value * 1000.0
        "mw" -> value / 1000.0
        else -> value
    }

    /** Palauttaa energian wattitunteina. */
    fun energyToWh(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "wh" -> value
        "kwh" -> value * 1000.0
        "j" -> value / 3600.0
        else -> value
    }

    /** Palauttaa virran ampeereina. */
    fun currentToA(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "a" -> value
        "ma" -> value / 1000.0
        else -> value
    }

    /** Palauttaa jännitteen voltteina. */
    fun voltageToV(value: Double, unit: String): Double = when (normalizeUnit(unit)) {
        "v" -> value
        "mv" -> value / 1000.0
        else -> value
    }

    /** Auttaa käsittelemään °-merkin yksikön alussa. */
    private object Unit {
        fun appendTo(sb: StringBuilder) {
            // °C -> c ja °F -> f: aste-merkki jätetään pois.
        }
    }
}
