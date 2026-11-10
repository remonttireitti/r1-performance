package fi.remonttireitti.r1.measurement

/**
 * Mittauksen yksi historiapiste.
 *
 * Piste kerää samalla tavalla ne luvut, joita mittausnäkymän kaikiossa
 * piirtyy: COP, tehot ja ilman lämpötilat.
 *
 * @param tMillis pisteen ajankohta
 * @param cop laskettu COP
 * @param coolingKw jäähdytysteho (kW)
 * @param heatingKw lauhdutinpuolen lämpöteho (kW)
 * @param electricalKw sähköteho (kW)
 * @param evapAirInC höyrystin: ilma sisään (°C)
 * @param evapAirOutC höyrystin: ilma ulos (°C)
 * @param condAirInC lauhdutin: ilma sisään (°C)
 * @param condAirOutC lauhdutin: ilma ulos (°C)
 */
data class HistoryPoint(
    val tMillis: Long,
    val cop: Double? = null,
    val coolingKw: Double? = null,
    val heatingKw: Double? = null,
    val electricalKw: Double? = null,
    val evapAirInC: Double? = null,
    val evapAirOutC: Double? = null,
    val condAirInC: Double? = null,
    val condAirOutC: Double? = null,
) {
    /**
     * Onko pisteen arvot samat kuin toisessa pisteessä.
     *
     * Käytetään historiaa täyttäessä: turhia pisteitä ei lisätä, jos mitään
     * ei ole muuttunut.
     */
    fun sameValues(other: HistoryPoint): Boolean =
        cop == other.cop &&
            coolingKw == other.coolingKw &&
            heatingKw == other.heatingKw &&
            electricalKw == other.electricalKw &&
            evapAirInC == other.evapAirInC &&
            evapAirOutC == other.evapAirOutC &&
            condAirInC == other.condAirInC &&
            condAirOutC == other.condAirOutC
}

/**
 * Mittauksen historia: rajattu määrä viimeisimpiä pisteitä.
 *
 * Historia on vain muistissa - mittauksen jälkeen käyrä näkyy, mutta mitään
 * ei tallenneta levylle.
 *
 * @param maxPoints enimmäismäärä pisteitä (vanhin poistuu ylityksessä)
 */
class SampleHistory(val maxPoints: Int = 240) {

    private val items = mutableListOf<HistoryPoint>()

    /** Lisää pisteen ja poistaa vanhimmat pisteet, jos raja ylittyy. */
    fun add(point: HistoryPoint) {
        if (maxPoints <= 0) return
        items.add(point)
        while (items.size > maxPoints) {
            items.removeAt(0)
        }
    }

    /** Pisteet vanhimmasta uusimpaan. */
    fun points(): List<HistoryPoint> = items.toList()

    /** Tyhjentää historian. */
    fun clear() {
        items.clear()
    }

    /** Viimeisin piste. */
    val latest: HistoryPoint? get() = items.lastOrNull()

    /** Pistemäärä. */
    val size: Int get() = items.size
}

/**
 * Kaavion mittari.
 *
 * Ilman lämpötiloissa näytetään kumpikin puoli (sisään ja ulos), joten niillä
 * on kaksi sarjaa.
 */
enum class TrendMetric(
    /** Mittarin nimi käyttöliittymässä. */
    val label: String,
    /** Mittarin yksikkö. */
    val unit: String,
) {
    /** Jäähdytysteho (kW). */
    CoolingCapacity("Jäähdytysteho", "kW"),

    /** COP. */
    Cop("COP", ""),

    /** Höyrystinpuolen ilman lämpötila. */
    EvapAir("Höyrystin ilma", "°C"),

    /** Lauhdutinpuolen ilman lämpötila. */
    CondAir("Lauhdutin ilma", "°C"),

    /** Sähköteho (kW). */
    Electrical("Sähköteho", "kW"),
    ;

    /** Ensimmäisen sarjan arvo pisteestä. */
    fun primary(point: HistoryPoint): Double? = when (this) {
        CoolingCapacity -> point.coolingKw
        Cop -> point.cop
        EvapAir -> point.evapAirInC
        CondAir -> point.condAirInC
        Electrical -> point.electricalKw
    }

    /** Toisen sarjan arvo pisteestä (ilman lämpötilat: ulos). */
    fun secondary(point: HistoryPoint): Double? = when (this) {
        EvapAir -> point.evapAirOutC
        CondAir -> point.condAirOutC
        else -> null
    }

    /** Ensimmäisen sarjan nimi (ilman lämpötilat: sisään). */
    fun primaryLabel(): String = when (this) {
        EvapAir -> "sisään"
        CondAir -> "sisään"
        else -> label
    }

    /** Toisen sarjan nimi, jos mittarilla on kaksi sarjaa. */
    fun secondaryLabel(): String? = when (this) {
        EvapAir -> "ulos"
        CondAir -> "ulos"
        else -> null
    }
}
