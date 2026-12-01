package fi.remonttireitti.r1.measurement

/**
 * Mittauksen yksi historiapiste.
 *
 * Piste kerää samalla tavalla ne luvut, joita mittauksen näkymä näyttää:
 * paineet, lämpötilat, tehot ja COP. Kentät on nimetty bc-smartappin
 * verkko-UI:n mittarimäärittelyjen (R1_MEASUREMENT_DEFINITIONS) mukaan, jotta
 * sama mittari löytyy molemmista käyttöliittymistä.
 *
 * @param tMillis pisteen ajankohta
 * @param source arvon lähde ("device" = laite, "manual" = käsin syötetty)
 * @param cop laskettu COP
 * @param coolingKw jäähdytysteho (kW)
 * @param heatingKw lauhdutuspuolen lämpöteho (kW)
 * @param electricalKw sähköteho (kW) - COP-laskennan lähtöarvo
 * @param electricalW sähköteho (W) - sama luku kuin verkko-UI:ssa
 * @param electricalCurrentA sähkövirta (A)
 * @param electricalVoltageV sähköjännite (V)
 * @param electricalPowerFactor tehokerroin
 * @param pLowBarG matalapaine (bar(g))
 * @param pHighBarG korkeapaine (bar(g))
 * @param tSuctionC imuputken mitattu lämpötila (°C)
 * @param tDischargeC kuumakaasun lämpötila (°C)
 * @param tLiquidC nestelinjan lämpötila (°C)
 * @param tCoilC kennon lämpötila (°C)
 * @param tExpansionOutC paisuntaventtiilin jälkeinen lämpötila (°C)
 * @param evapCoilC imupuolen kennon lämpötila (°C)
 * @param condCoilC lauhdutuspuolen kennon lämpötila (°C)
 * @param evapInC imupuolen neste sisään (°C)
 * @param evapOutC imupuolen neste ulos (°C)
 * @param evapAirInC imupuolen ilma sisään (°C)
 * @param evapAirOutC imupuolen ilma ulos (°C)
 * @param evapAirHumidityInPct imapuolen ilma sisään (kosteus, %)
 * @param evapAirHumidityOutPct imapuolen ilma ulos (kosteus, %)
 * @param condInC lauhdutuspuolen neste sisään (°C)
 * @param condOutC lauhdutuspuolen neste ulos (°C)
 * @param condAirInC lauhdutuspuolen ilma sisään (°C)
 * @param condAirOutC lauhdutuspuolen ilma ulos (°C)
 */
data class HistoryPoint(
    val tMillis: Long,
    val source: String = TrendGroups.SOURCE_DEVICE,
    val cop: Double? = null,
    val coolingKw: Double? = null,
    val heatingKw: Double? = null,
    val electricalKw: Double? = null,
    val electricalW: Double? = null,
    /** Sähkövirta (A). */
    val electricalCurrentA: Double? = null,
    /** Sähköjännite (V). */
    val electricalVoltageV: Double? = null,
    /** Tehokerroin. */
    val electricalPowerFactor: Double? = null,
    val pLowBarG: Double? = null,
    val pHighBarG: Double? = null,
    /** Alipaine, bar(g), tyhjiöintikoetta varten. */
    val vacuumBarG: Double? = null,
    val tSuctionC: Double? = null,
    val tDischargeC: Double? = null,
    val tLiquidC: Double? = null,
    val tCoilC: Double? = null,
    val ilpIndoorCoilStartC: Double? = null,
    val ilpIndoorCoilEndC: Double? = null,
    val ilpOutdoorAmbientC: Double? = null,
    val tExpansionOutC: Double? = null,
    val evapCoilC: Double? = null,
    val condCoilC: Double? = null,
    val evapInC: Double? = null,
    val evapOutC: Double? = null,
    val evapAirInC: Double? = null,
    val evapAirOutC: Double? = null,
    /** Höyrystinpuolen ilman sisään tulo kosteus (%). */
    val evapAirHumidityInPct: Double? = null,
    /** Höyrystinpuolen ilman ulos tulo kosteus (%). */
    val evapAirHumidityOutPct: Double? = null,
    val condInC: Double? = null,
    val condOutC: Double? = null,
    val condAirInC: Double? = null,
    val condAirOutC: Double? = null,
    /** Lauhdutuspuolen ilman sisään tulo kosteus (%). */
    val condAirHumidityInPct: Double? = null,
    /** Lauhdutuspuolen ilman ulos tulo kosteus (%). */
    val condAirHumidityOutPct: Double? = null,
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
            electricalW == other.electricalW &&
            electricalCurrentA == other.electricalCurrentA &&
            electricalVoltageV == other.electricalVoltageV &&
            electricalPowerFactor == other.electricalPowerFactor &&
            pLowBarG == other.pLowBarG &&
            pHighBarG == other.pHighBarG &&
            vacuumBarG == other.vacuumBarG &&
            tSuctionC == other.tSuctionC &&
            tDischargeC == other.tDischargeC &&
            tLiquidC == other.tLiquidC &&
            tCoilC == other.tCoilC &&
            ilpIndoorCoilStartC == other.ilpIndoorCoilStartC &&
            ilpIndoorCoilEndC == other.ilpIndoorCoilEndC &&
            ilpOutdoorAmbientC == other.ilpOutdoorAmbientC &&
            tExpansionOutC == other.tExpansionOutC &&
            evapCoilC == other.evapCoilC &&
            condCoilC == other.condCoilC &&
            evapInC == other.evapInC &&
            evapOutC == other.evapOutC &&
            evapAirInC == other.evapAirInC &&
            evapAirOutC == other.evapAirOutC &&
            evapAirHumidityInPct == other.evapAirHumidityInPct &&
            evapAirHumidityOutPct == other.evapAirHumidityOutPct &&
            condInC == other.condInC &&
            condOutC == other.condOutC &&
            condAirInC == other.condAirInC &&
            condAirOutC == other.condAirOutC &&
            condAirHumidityInPct == other.condAirHumidityInPct &&
            condAirHumidityOutPct == other.condAirHumidityOutPct
}

/**
 * Mittauksen historia: rajattu määrä viimeisimpiä pisteitä.
 *
 * Historia on vain muistissa - mittauksen jälkeen kaavio näkyy, mutta mitään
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
 * Mittarit ovat samat kuin bc-smartappin verkko-UI:ssa
 * (R1_MEASUREMENT_DEFINITIONS): sama avain, sama nimi ja sama yksikkö.
 * Jokainen mittari kuuluu yhteen mittausryhmään, joten trendi piirtyy
 * ryhmäkaavioina ilman erillistä mittarin valintaa.
 *
 * @param key mittarin avain (sama kuin verkko-UI:ssa)
 * @param label mittarin nimi (sama kuin verkko-UI:ssa)
 * @param unit mittarin yksikkö (sama kuin verkko-UI:ssa; COP:lla tyhjä)
 * @param section mittausryhmä (sama kuin verkko-UI:ssa)
 */
enum class TrendMetric(
    /** Mittarin avain. */
    val key: String,
    /** Mittarin nimi käyttöliittymässä. */
    val label: String,
    /** Mittarin yksikkö. */
    val unit: String,
    /** Mittausryhmä. */
    val section: TrendSection,
) {
    /** Matalapaine. */
    PLowBarG("p_low_barg", "Matalapaine", "bar(g)", TrendSection.REFRIGERANT),

    /** Korkeapaine. */
    PHighBarG("p_high_barg", "Korkeapaine", "bar(g)", TrendSection.REFRIGERANT),

    /** Imuputken mitattu lämpötila. */
    TSuctionC("t_suction_c", "Imuputki ennen kompressoria", "°C", TrendSection.REFRIGERANT),

    /** Kuumakaasun lämpötila. */
    TDischargeC("t_discharge_c", "Kuumakaasun lämpötila", "°C", TrendSection.REFRIGERANT),

    /** Nestelinjan lämpötila. */
    TLiquidC("t_liquid_c", "Nestelinjan lämpötila", "°C", TrendSection.REFRIGERANT),

    /** Kennon lämpötila. */
    TCoilC("t_coil_c", "Kennon lämpötila · CH4", "°C", TrendSection.REFRIGERANT),

    /** ILP:n sisäkennon alkupään lämpötila. */
    IlpIndoorCoilStartC("ilp_t7_indoor_coil_start_c", "T7 · Sisäkennon alkupää", "°C", TrendSection.REFRIGERANT),

    /** ILP:n sisäkennon loppupään lämpötila. */
    IlpIndoorCoilEndC("ilp_t8_indoor_coil_end_c", "T8 · Sisäkennon loppupää", "°C", TrendSection.REFRIGERANT),
    IlpOutdoorAmbientC("ilp_outdoor_ambient_c", "Ulkoilma · käsin", "°C", TrendSection.AMBIENT),

    /** Paisuntaventtiilin jälkeinen lämpötila. */
    TExpansionOutC("t_expansion_out_c", "Paisuntaventtiilin jälkeen", "°C", TrendSection.REFRIGERANT),

    /** Imupuolen neste sisään. */
    EvapInC("evap_in_c", "Imupuolen neste sisään", "°C", TrendSection.EVAP),

    /** Imupuolen neste ulos. */
    EvapOutC("evap_out_c", "Imupuolen neste ulos", "°C", TrendSection.EVAP),

    /** Imupuolen ilma sisään. */
    EvapAirInC("evap_air_in_c", "Imupuolen ilma sisään", "°C", TrendSection.EVAP),

    /** Imupuolen ilma ulos. */
    EvapAirOutC("evap_air_out_c", "Imupuolen ilma ulos", "°C", TrendSection.EVAP),

    /** Imapuolen ilman sisaan tulo kosteus. */
    EvapAirHumidityInPct("evap_air_humidity_in_pct", "Imupuolen ilma sisään (kosteus)", "%", TrendSection.EVAP),

    /** Imapuolen ilman ulos tulo kosteus. */
    EvapAirHumidityOutPct("evap_air_humidity_out_pct", "Imupuolen ilma ulos (kosteus)", "%", TrendSection.EVAP),

    /** Imupuolen kennon lämpötila. */
    EvapCoilC("evap_coil_c", "Imupuolen kennon lämpötila", "°C", TrendSection.EVAP),

    /** Lauhdutuspuolen neste sisään. */
    CondInC("cond_in_c", "Lauhdutuspuolen neste sisään", "°C", TrendSection.COND),

    /** Lauhdutuspuolen neste ulos. */
    CondOutC("cond_out_c", "Lauhdutuspuolen neste ulos", "°C", TrendSection.COND),

    /** Lauhdutuspuolen ilma sisään. */
    CondAirInC("cond_air_in_c", "Lauhdutuspuolen ilma sisään", "°C", TrendSection.COND),

    /** Lauhdutuspuolen ilma ulos. */
    CondAirOutC("cond_air_out_c", "Lauhdutuspuolen ilma ulos", "°C", TrendSection.COND),

    /** Lauhdutuspuolen ilman sisään tulo kosteus. */
    CondAirHumidityInPct("cond_air_humidity_in_pct", "Lauhdutuspuolen ilma sisään (kosteus)", "%", TrendSection.COND),

    /** Lauhdutuspuolen ilman ulos tulo kosteus. */
    CondAirHumidityOutPct("cond_air_humidity_out_pct", "Lauhdutuspuolen ilma ulos (kosteus)", "%", TrendSection.COND),

    /** Lauhdutuspuolen kennon lämpötila. */
    CondCoilC("cond_coil_c", "Lauhdutuspuolen kennon lämpötila", "°C", TrendSection.COND),

    /** Sähköteho watteina. */
    ElectricalPowerW("electrical_power_w", "Sähköteho", "W", TrendSection.ELECTRICAL),

    /** Sahkovirta. */
    ElectricalCurrentA("electrical_current_a", "Sähkövirta (AC)", "A", TrendSection.ELECTRICAL),

    /** Sahkojannite. */
    ElectricalVoltageV("electrical_voltage_v", "Sähköjännite", "V", TrendSection.ELECTRICAL),

    /** Tehokerroin. */
    ElectricalPowerFactor("electrical_power_factor", "Tehokerroin", "", TrendSection.ELECTRICAL),

    /** Jäähdytysteho. */
    CoolingCapacityKw("cooling_capacity_kw", "Jäähdytysteho", "kW", TrendSection.CALCULATED),

    /** Lämpöteho. */
    HeatingCapacityKw("heating_capacity_kw", "Lämpöteho", "kW", TrendSection.CALCULATED),

    /** COP. */
    Cop("cop", "COP", "", TrendSection.CALCULATED),
    ;

    /**
     * Mittarin arvo historiapisteestä.
     *
     * Palauttaa null, jos mittarille ei ole arvoa kyseisessä pisteessä.
     */
    fun value(point: HistoryPoint): Double? = when (this) {
        PLowBarG -> point.pLowBarG
        PHighBarG -> point.pHighBarG
        TSuctionC -> point.tSuctionC
        TDischargeC -> point.tDischargeC
        TLiquidC -> point.tLiquidC
        TCoilC -> point.tCoilC
        IlpIndoorCoilStartC -> point.ilpIndoorCoilStartC
        IlpIndoorCoilEndC -> point.ilpIndoorCoilEndC
        IlpOutdoorAmbientC -> point.ilpOutdoorAmbientC
        TExpansionOutC -> point.tExpansionOutC
        EvapInC -> point.evapInC
        EvapOutC -> point.evapOutC
        EvapAirInC -> point.evapAirInC
        EvapAirOutC -> point.evapAirOutC
        EvapAirHumidityInPct -> point.evapAirHumidityInPct
        EvapAirHumidityOutPct -> point.evapAirHumidityOutPct
        EvapCoilC -> point.evapCoilC
        CondInC -> point.condInC
        CondOutC -> point.condOutC
        CondAirInC -> point.condAirInC
        CondAirOutC -> point.condAirOutC
        CondAirHumidityInPct -> point.condAirHumidityInPct
        CondAirHumidityOutPct -> point.condAirHumidityOutPct
        CondCoilC -> point.condCoilC
        ElectricalPowerW -> point.electricalW
        ElectricalCurrentA -> point.electricalCurrentA
        ElectricalVoltageV -> point.electricalVoltageV
        ElectricalPowerFactor -> point.electricalPowerFactor
        CoolingCapacityKw -> point.coolingKw
        HeatingCapacityKw -> point.heatingKw
        Cop -> point.cop
    }

    companion object {
        /**
         * Mittari avaimen perusteella.
         *
         * @param key mittarin avain
         * @return mittari, tai null jos avainta ei tunneta
         */
        fun byKey(key: String): TrendMetric? = entries.firstOrNull { it.key == key }
    }
}
