package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.data.R1Project
import kotlin.math.abs

/**
 * ILP:n toimintilan tunnistus ja ilmapuolen näkyvyyssäännöt.
 *
 * Säännöt ovat samat kuin bc-smartappin verkkokäyttöliittymässä, jotta
 * tabletti näyttää saman tilan ja saman mittauskokoonpanon kuin verkko.
 *
 * ILP:n 4-tieventtiili kääntää saman putken suunnan:
 *  - jäähdytyksessä T1 (paksu putki) on imukaasu ja ulkoyksikön kenno T3 on
 *    lauhdutin eli lämmin,
 *  - lämmityksessä T1 on kuumakaasu ja T3 on ulkoyksikön höyrystin eli kylmä.
 */
object IlpOperatingMode {

    /** Lämpötilaero, jolla ilman lämpötilaerosta erotetaan jäähdytys ja lämmitys (K). */
    const val MODE_DELTA_K = 1.5

    /** Pienin kylmäaineen lämpötilaero, jolla tila erotetaan toisestaan (K). */
    const val REFRIGERANT_DELTA_K = 1.0

    /** Lämpötilaero kennon pinnan ja puhallusilman välillä (K). */
    const val COIL_SURFACE_DELTA_K = 1.5

    /**
     * Puhallusilman lämpeneminen, jonka jälkeen lämpenemisen loppuminen tarkoittaa
     * sulatusta (K).
     */
    const val DEFROST_SUPPLY_DELTA_K = 3.0

    /** Lämpönvaihtimen puoli. */
    enum class Side { Evaporator, Condenser }

    /**
     * Käsin valittu toimintila projektin asetuksesta.
     *
     * `cooling` ja `heating` ovat kiinteitä tiloja, jotka voittavat
     * automaattisen tunnistuksen. `auto` ja muut arvot eivät valitse tilaa.
     *
     * @param operatingMode projektin `operating_mode`
     * @return true = lämmitys, false = jäähdytys, null = automaattinen tunnistus
     */
    fun manualMode(operatingMode: String?): Boolean? = when (operatingMode) {
        "heating" -> true
        "cooling" -> false
        else -> null
    }

    /**
     * Tila kylmäaineen lämpötiloista.
     *
     * Kun T1 on kuumempi kuin ulkoyksikön kenno, kylmäaine jäähtyy ulkoyksikössä
     * ja laite on lämmitystilassa. Ero alle 1 K ei erota tiloja, jolloin
     * tunnusta ei käytetä.
     *
     * @param tSuctionC T1, paksu kylmäaineputki (°C)
     * @param tLiquidC T3, ulkoyksikön kenno (°C)
     * @return true = lämmitys, false = jäähdytys, null = ei erotettavissa
     */
    fun refrigerantMode(tSuctionC: Double?, tLiquidC: Double?): Boolean? {
        if (tSuctionC == null || tLiquidC == null) return null
        if (abs(tSuctionC - tLiquidC) < REFRIGERANT_DELTA_K) return null
        return tSuctionC > tLiquidC
    }

    /**
     * Sisäyksikön ilma: se puoli, jossa on sekä tulo- että lähtölämpötila.
     *
     * PC lähettää T5/T6 aina imupuolen avaimissa, mutta tabletti on joissakin
     * versioissa siirtänyt ne lämmityksessä lauhdutuspuolen avaimiin, jolloin
     * imupuolella ei ole ilmaa lainkaan. Siksi sisäyksikkö on se puoli, jossa
     * ilma on, ja vastapuolella ilmaa ei ole.
     *
     * @param evapAirInC imupuolen ilma sisään (°C)
     * @param evapAirOutC imupuolen ilma ulos (°C)
     * @param condAirInC lauhdutuspuolen ilma sisään (°C)
     * @param condAirOutC lauhdutuspuolen ilma ulos (°C)
     * @return puoli, jossa sisäyksikön ilma on, tai null kun kummallakaan ei ole
     */
    fun indoorAirSide(
        evapAirInC: Double?,
        evapAirOutC: Double?,
        condAirInC: Double?,
        condAirOutC: Double?,
    ): Side? {
        if (evapAirInC != null && evapAirOutC != null) return Side.Evaporator
        if (condAirInC != null && condAirOutC != null) return Side.Condenser
        return null
    }

    /**
     * Sisäyksikön ilman lämpötilaero (K).
     *
     * Lämmityksessä ilma lämpiää (positiivinen), jäähdytyksessä viilenee.
     *
     * @param side puoli, jossa sisäyksikön ilma on
     * @param inC ilman tuloslämpötila (°C)
     * @param outC ilman lähtöslämpötila (°C)
     * @return lämpötilaero (K) tai null
     */
    fun indoorAirDelta(side: Side?, inC: Double?, outC: Double?): Double? {
        if (side == null || inC == null || outC == null) return null
        return outC - inC
    }

    /**
     * Tila ilman lämpötilaerosta.
     *
     * @param deltaC sisäyksikön ilman lämpötilaero (K)
     * @return true = lämmitys, false = jäähdytys, null = ei erotettavissa
     */
    fun indoorAirMode(deltaC: Double?): Boolean? = when {
        deltaC == null -> null
        deltaC >= MODE_DELTA_K -> true
        deltaC <= -MODE_DELTA_K -> false
        else -> null
    }

    /**
     * Sisäyksikön puhallusilman lämpötila (lähtö).
     *
     * Sisäyksikkö on se puoli, jossa on sekä tulo- että lähtölämpötila.
     *
     * @param evapAirInC imupuolen ilma sisään (°C)
     * @param evapAirOutC imupuolen ilma ulos (°C)
     * @param condAirInC lauhdutuspuolen ilma sisään (°C)
     * @param condAirOutC lauhdutuspuolen ilma ulos (°C)
     * @return lähtölämpötila (°C) tai null, kun sisäyksikön ilmaa ei mitata
     */
    fun indoorOutletAirC(
        evapAirInC: Double?,
        evapAirOutC: Double?,
        condAirInC: Double?,
        condAirOutC: Double?,
    ): Double? {
        val side = indoorAirSide(evapAirInC, evapAirOutC, condAirInC, condAirOutC) ?: return null
        return if (side == Side.Condenser) condAirOutC else evapAirOutC
    }

    /**
     * Sisäyksikön kennon pinnan lämpötila johdetaan puhallusilman lämpötilasta.
     *
     * Sisäkennolla ei ole luotettavaa lämpötila-anturia, eikä kennon
     * lämpötila yksinään kerro olennaista. Pinnan lämpötila voidaan silti
     * arvioida puhallusilman lämpötilasta: jäähdytyksessä kenno on 1–2 K
     * puhallusilmaa kylmämpi ja lämmityksessä 1–2 K lämpimämpi.
     *
     * @param heating ILP:n tila: true = lämmitys, false = jäähdytys,
     *   null = tila epäselvä
     * @param outletAirC sisäyksikön puhallusilman lämpötila (°C)
     * @return kennon pinnan lämpötila (°C) tai null
     */
    fun indoorCoilTemperature(heating: Boolean?, outletAirC: Double?): Double? {
        if (outletAirC == null) return null
        return when (heating) {
            true -> outletAirC + COIL_SURFACE_DELTA_K
            false -> outletAirC - COIL_SURFACE_DELTA_K
            null -> null
        }
    }

    /**
     * Onko laite sulatustilassa.
     *
     * Sulatus tunnistetaan lämmityksen puhallusilman lämpenemisen
     * romahtamisesta: ilma lämpeni ennen vähintään [DEFROST_SUPPLY_DELTA_K] ja
     * nyt ei lämpe lainkaan. Sisäkennolla ei ole luotettavaa lämpötila-anturia,
     * joten muuta tunnusmerkkiä ei ole.
     *
     * @param heating ILP:n tila: true = lämmitys
     * @param indoorDelta sisäilman lämpötilaero nyt (K)
     * @param previousIndoorDelta sisäilman lämpötilaero edellisellä lukemalla (K)
     * @return onko sulatus käynnissä
     */
    fun defrostDetected(
        heating: Boolean,
        indoorDelta: Double?,
        previousIndoorDelta: Double?,
    ): Boolean = heating &&
        indoorDelta != null &&
        previousIndoorDelta != null &&
        previousIndoorDelta >= DEFROST_SUPPLY_DELTA_K &&
        indoorDelta <= 0.0

    /**
     * Ilmapuolen kosteuspisteet mittausnäkymään.
     *
     * ILP:lla oma sääntö: jäähdytyksessä sisäilman tulo ja lähtö sekä
     * ulkoilman tulo, lämmityksessä vain ulkoilman tulo. Muilla ilmapuolilla
     * näytetään vain ne pisteet, joista on arvo.
     *
     * @param ilp onko laite ilma-ilmalämpöpumppu
     * @param heating ILP:n tila: true = lämmitys
     * @param evapInPct imupuolen tuloilmankosteus (%)
     * @param evapOutPct imupuolen lähtöilmankosteus (%)
     * @param condInPct lauhdutuspuolen tuloilmankosteus (%)
     * @param condOutPct lauhdutuspuolen lähtöilmankosteus (%)
     * @return näytettävät anturiroolit
     */
    fun humidityRoles(
        ilp: Boolean,
        heating: Boolean,
        evapInPct: Double?,
        evapOutPct: Double?,
        condInPct: Double?,
        condOutPct: Double?,
    ): List<ProbeRole> {
        if (ilp) {
            // Lämmityksessä sisäyksikkö on lauhdutuspuoli, jossa ilmaa lämmitetään:
            // siinä kosteutta ei mitata, ja vain ulkoilman tulo näytetään.
            return if (heating) {
                listOf(ProbeRole.EvapAirInHumidity)
            } else {
                listOf(
                    ProbeRole.EvapAirInHumidity,
                    ProbeRole.EvapAirOutHumidity,
                    ProbeRole.CondAirInHumidity,
                )
            }
        }
        return buildList {
            if (evapInPct != null) add(ProbeRole.EvapAirInHumidity)
            if (evapOutPct != null) add(ProbeRole.EvapAirOutHumidity)
            if (condInPct != null) add(ProbeRole.CondAirInHumidity)
            if (condOutPct != null) add(ProbeRole.CondAirOutHumidity)
        }
    }

    /**
     * Ilmapuolen ilmamäärän pisteet mittausnäkymään.
     *
     * ILP:lla vain sisäyksikön ilmamäärä mitataan, muilla ilmapuolilla kumpikin.
     * Jäähdytyksessä sisäyksikkö on imupuoli, lämmityksessä lauhdutuspuoli.
     *
     * @param ilp onko laite ilma-ilmalämpöpumppu
     * @param heating ILP:n tila: true = lämmitys
     * @param evapAir onko imupuolen väliaine ilma
     * @param condAir onko lauhdutuspuolen väliaine ilma
     * @return näytettävät anturiroolit
     */
    fun airflowRoles(
        ilp: Boolean,
        heating: Boolean,
        evapAir: Boolean,
        condAir: Boolean,
    ): List<ProbeRole> = if (ilp) {
        listOf(if (heating) ProbeRole.CondAirVolumeFlow else ProbeRole.AirVolumeFlow)
    } else {
        buildList {
            if (evapAir) add(ProbeRole.AirVolumeFlow)
            if (condAir) add(ProbeRole.CondAirVolumeFlow)
        }
    }
}
