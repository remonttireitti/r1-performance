package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import kotlin.math.abs
import kotlin.math.max

/**
 * Mittauksen luotettavuuden analyysit.
 *
 * Sama logiikka kuin R1 Mittari PC -sovelluksessa ja verkkokäyttöliittymässä:
 *
 *  1. **Lähestymislämpötila** - kuinka lähellä puolen lähtölämpötila on
 *     kylmäaineen kylläislämpötila. Pieni lämpötilaero tekee lämpötehosta
 *     erittäin herkän yhden asteen mittausvirheelle.
 *  2. **Energiatasapainon ristiintarkistus** - kylmäainepuolen entalpiasta
 *     laskettu lämpöteho verrataan liuospuolen lämpötehoon.
 *  3. **Kylmäaineen vajaus / ylitäyttö** - tulistuksen ja alijäähdytyksen
 *     yhdistelmä kertoo kylmäainemäärän suunnasta.
 *
 * Kaikki laskennat tehdään tässä yhdessä paikassa, jotta Android-, Windows-
 * ja web-versio pysyvät samoissa luvuissa. Varoitustekstit muodostetaan
 * [AssessmentEngine]-ssä, joka käyttää näitä tuloksia.
 */
object PerformanceAnalysis {

    /** Ilmakehän paine (bar). */
    const val ATMOSPHERE_BAR = 1.01325

    /** Lähestymislämpötilan raja (K): alle tämän lämpöteho on epäluotettava. */
    const val APPROACH_MIN_K = 3.0

    /** Energiatasapainon poikkeama, jonka yli mennessä varoitetaan (%). */
    const val BALANCE_WARNING_PCT = 10.0

    /** Energiatasapainon poikkeama, jonka yli mennessä huomautetaan (%). */
    const val BALANCE_NOTE_PCT = 5.0

    /** Pienin lämpöteho, jota energiatasapainossa vertailutaan (kW). */
    const val MIN_COMPARABLE_KW = 0.1

    /** Tulistus, jonka yli mennessä kylmäainetta voi olla liian vähän (K). */
    const val UNDERCHARGE_SUPERHEAT_K = 12.0

    /** Alijäähdytyksen raja kylmäaineen vajaudelle (K). */
    const val UNDERCHARGE_SUBCOOLING_K = 2.0

    /** Alijäähdytyksen raja kylmäaineen ylitäytölle (K). */
    const val OVERCHARGE_SUBCOOLING_K = 8.0

    /** Tulistuksen raja kylmäaineen ylitäytölle (K). */
    const val OVERCHARGE_SUPERHEAT_K = 3.0

    /** Liuospuolen lämpötilaeron raja: alle tämän lämpöteho on virheherkkä (K). */
    const val FLUID_DELTA_MIN_K = 3.0

    /**
     * Lähestymislämpötilat (K).
     *
     * @param evaporatorK höyrystinpuolen lämpötilaero (K)
     * @param condenserK lauhdutinpuolen lämpötilaero (K)
     */
    data class Approach(
        val evaporatorK: Double? = null,
        val condenserK: Double? = null,
    ) {
        /** Onko höyrystinpuolen lämpötilaero liian pieni? */
        val evaporatorTooSmall: Boolean
            get() = tooSmall(evaporatorK)

        /** Onko lauhdutinpuolen lämpötilaero liian pieni? */
        val condenserTooSmall: Boolean
            get() = tooSmall(condenserK)

        private fun tooSmall(value: Double?): Boolean =
            value != null && abs(value) < APPROACH_MIN_K
    }

    /**
     * Liuospuolen lämpötilaerot (K).
     *
     * Lämpöteho lasketaan liuospuolelta näiden erojen kautta
     * (Q = m_dot · cp · ΔT), joten pieni ero tekee lämpötehosta herkän
     * yhden asteen mittausvirheelle.
     *
     * @param evaporatorK höyrystinpuolen lämpötilaero (K)
     * @param condenserK lauhdutinpuolen lämpötilaero (K)
     */
    data class FluidDelta(
        val evaporatorK: Double? = null,
        val condenserK: Double? = null,
    ) {
        /** Onko höyrystinpuolen lämpötilaero liian pieni? */
        val evaporatorTooSmall: Boolean
            get() = tooSmall(evaporatorK)

        /** Onko lauhdutinpuolen lämpötilaero liian pieni? */
        val condenserTooSmall: Boolean
            get() = tooSmall(condenserK)

        private fun tooSmall(value: Double?): Boolean =
            value != null && abs(value) < FLUID_DELTA_MIN_K
    }

    /**
     * Energiatasapainon vertailu.
     *
     * @param refrigerantKw kylmäainepuolen lämpöteho (kW)
     * @param fluidKw liuospuolen lämpöteho (kW), suuruutena
     * @param deviationPct poikkeama (%)
     * @param heatingMode vertailtiinko lauhdutuspuolta
     * @param skippedReason perustelu, jos vertailua ei tehty
     */
    data class EnergyBalance(
        val refrigerantKw: Double? = null,
        val fluidKw: Double? = null,
        val deviationPct: Double? = null,
        val heatingMode: Boolean = false,
        val skippedReason: String? = null,
    ) {
        /** Onko vertailu tehty ja poikkeama tiedossa? */
        val comparable: Boolean
            get() = deviationPct != null
    }

    /**
     * Kylmäaineen määrän tila.
     *
     * @param undercharged kylmäainetta on liian vähän
     * @param overcharged kylmäainetta on liikaa
     */
    data class ChargeState(
        val undercharged: Boolean = false,
        val overcharged: Boolean = false,
    )

    /**
     * Analyysin tulos.
     *
     * @param approach lähestymislämpötilat
     * @param fluidDelta liuospuolen lämpötilaerot
     * @param balance energiatasapainon vertailu
     * @param charge kylmäaineen määrän tila
     */
    data class Result(
        val approach: Approach = Approach(),
        val fluidDelta: FluidDelta = FluidDelta(),
        val balance: EnergyBalance = EnergyBalance(),
        val charge: ChargeState = ChargeState(),
    )

    /**
     * Laskee mittauksen luotettavuuden analyysit.
     *
     * @param sensors anturien lukemat (anturit ja käsinarvot yhdistettyinä)
     * @param cop kylmäpiirin COP-laskennan tulos
     * @param evapCapacityKw höyrystinpuolen lämpöteho (kW)
     * @param condCapacityKw lauhdutinpuolen lämpöteho (kW)
     * @param heatingMode mitataanko lämmitystoimintoa
     * @param refrigerant kylmäaine
     * @param properties kylmäaineen termodynamiikka
     */
    fun evaluate(
        sensors: SensorSnapshot,
        cop: CopCalculator.Result?,
        evapCapacityKw: Double?,
        condCapacityKw: Double?,
        heatingMode: Boolean,
        refrigerant: String,
        properties: RefrigerantProperties,
    ): Result {
        val approach = Approach(
            evaporatorK = approachK(
                outletC = sensors.evapOutC ?: sensors.evapAirOutC,
                saturationC = cop?.evaporationTempC,
            ),
            condenserK = approachK(
                outletC = sensors.condOutC ?: sensors.condAirOutC,
                saturationC = cop?.condensingTempC,
            ),
        )
        val fluidDelta = FluidDelta(
            evaporatorK = fluidDeltaK(sensors.evapInC, sensors.evapOutC)
                ?: fluidDeltaK(sensors.evapAirInC, sensors.evapAirOutC),
            condenserK = fluidDeltaK(sensors.condInC, sensors.condOutC)
                ?: fluidDeltaK(sensors.condAirInC, sensors.condAirOutC),
        )
        return Result(
            approach = approach,
            fluidDelta = fluidDelta,
            balance = energyBalance(
                sensors = sensors,
                cop = cop,
                evapCapacityKw = evapCapacityKw,
                condCapacityKw = condCapacityKw,
                heatingMode = heatingMode,
                refrigerant = refrigerant,
                properties = properties,
            ),
            charge = chargeState(cop),
        )
    }

    /**
     * Lähestymislämpötila: puolen lähtölämpötila miinus kylläislämpötila.
     *
     * @param outletC lämpötila höyrystimen tai lauhduttimen jälkeen (°C)
     * @param saturationC kylmäaineen kylläislämpötila (°C)
     * @return lämpötilaero (K) tai null, jos jokin arvo puuttuu
     */
    private fun approachK(outletC: Double?, saturationC: Double?): Double? {
        if (outletC == null || saturationC == null) return null
        return outletC - saturationC
    }

    /**
     * Liuospuolen lämpötilaero: lähtölämpötila miinus lopputlämpötila.
     *
     * @param inC lämpötila ennen lämmönvaihtinta (°C)
     * @param outC lämpötila lämmönvaihtimen jälkeen (°C)
     * @return lämpötilaero (K) tai null, jos jokin arvo puuttuu
     */
    private fun fluidDeltaK(inC: Double?, outC: Double?): Double? {
        if (inC == null || outC == null) return null
        return inC - outC
    }

    /**
     * Energiatasapainon vertailu.
     *
     * Jäähdytyksessä verrataan kylmäainepuolen kylmätehoa
     * ([CopCalculator.Result.coolingCapacityKw]) höyrystinpuolen lämpötehoon.
     * Lämmityksessä verrataan lauhdutuspuolta: kylmäainepuolen lämpöteho
     * lasketaan massavirrasta ja entalpiasta (h₂ − h₁) ja liuospuolen
     * lämpöteho on lauhdutinpuolen lämpöteho.
     */
    private fun energyBalance(
        sensors: SensorSnapshot,
        cop: CopCalculator.Result?,
        evapCapacityKw: Double?,
        condCapacityKw: Double?,
        heatingMode: Boolean,
        refrigerant: String,
        properties: RefrigerantProperties,
    ): EnergyBalance {
        if (heatingMode) {
            val refrigerantKw = heatingRefrigerantKw(sensors, cop, refrigerant, properties)
            if (refrigerantKw == null) {
                return EnergyBalance(
                    heatingMode = true,
                    skippedReason = "Lämmitystilassa kylmäainepuolen lämpötehoa ei voitu " +
                        "laskea: kuumakaasun entalpia lauhdumispaineessa ei ole saatavilla " +
                        "(puuttuu korkeapaine, kuumakaasun lämpötila tai massavirta).",
                )
            }
            if (condCapacityKw == null) {
                return EnergyBalance(
                    heatingMode = true,
                    skippedReason = "Lämmitystilassa lauhdutuspuolen lämpöteho puuttuu, " +
                        "joten energiatasapainoa ei voi tarkistaa.",
                )
            }
            return compare(refrigerantKw, condCapacityKw, heatingMode = true)
        }

        val refrigerantKw = cop?.coolingCapacityKw
        if (refrigerantKw == null) {
            return EnergyBalance(
                skippedReason = "Kylmäainepuolen lämpötehoa ei ole laskettu, joten " +
                    "energiatasapainoa ei voi tarkistaa.",
            )
        }
        if (evapCapacityKw == null) {
            return EnergyBalance(
                refrigerantKw = refrigerantKw,
                skippedReason = "Höyrystinpuolen lämpöteho puuttuu, joten energiatasapainoa " +
                    "ei voi tarkistaa.",
            )
        }
        return compare(refrigerantKw, evapCapacityKw, heatingMode = false)
    }

    /**
     * Kylmäainepuolen lämpöteho lämmitystilassa (kW).
     *
     * Lauhduttimessa kylmäaine luovuttaa lämpöä, joten teho on
     * Q = ṁ · (h₂ − h₁), jossa h₂ on kuumakaasun entalpia lauhdumispaineessa
     * ja h₁ imupuolen entalpia.
     */
    private fun heatingRefrigerantKw(
        sensors: SensorSnapshot,
        cop: CopCalculator.Result?,
        refrigerant: String,
        properties: RefrigerantProperties,
    ): Double? {
        val massFlow = cop?.massFlowKgS ?: return null
        val h1 = cop.suctionEnthalpyKjKg ?: return null
        val condensingTempC = cop.condensingTempC ?: return null
        val dischargeTempC = sensors.tDischargeC ?: return null
        val pressureBarG = sensors.pHighBarG ?: return null
        if (massFlow <= 0.0) return null
        return runCatching {
            val superheat = dischargeTempC - condensingTempC
            val h2 = properties.superheatedEnthalpy(
                fluid = refrigerant,
                pBarAbs = pressureBarG + ATMOSPHERE_BAR,
                superheatC = superheat,
            )
            properties.refrigerationCapacity(massFlow, h2, h1)
        }.getOrNull()
    }

    /**
     * Vertailee kylmäainepuolen ja liuospuolen lämpötehot.
     *
     * Vertailu tehdään vain, kun molemmat lämpötehot ovat saatavilla ja
     * suurempia kuin [MIN_COMPARABLE_KW].
     */
    private fun compare(
        refrigerantKw: Double,
        fluidKw: Double,
        heatingMode: Boolean,
    ): EnergyBalance {
        // Liuospuolen lämpöteho on itseisarvolta negatiivinen, kun lämpöä
        // luovutetaan (lauhdutin). Vertailussa käytetään suuruutta.
        val fluidMagnitude = abs(fluidKw)
        if (refrigerantKw <= MIN_COMPARABLE_KW || fluidMagnitude <= MIN_COMPARABLE_KW) {
            return EnergyBalance(
                refrigerantKw = refrigerantKw,
                fluidKw = fluidMagnitude,
                heatingMode = heatingMode,
                skippedReason = "Lämpötehot ovat liian pieniä vertailuun " +
                    "(${f2(refrigerantKw)} kW / ${f2(fluidMagnitude)} kW).",
            )
        }
        val deviation = abs(refrigerantKw - fluidMagnitude) /
            max(refrigerantKw, fluidMagnitude) * 100.0
        return EnergyBalance(
            refrigerantKw = refrigerantKw,
            fluidKw = fluidMagnitude,
            deviationPct = deviation,
            heatingMode = heatingMode,
        )
    }

    /**
     * Kylmäaineen vajaus ja ylitäyttö.
     *
     * Vajaus: suuri tulistus ja pieni alijäähdytys.
     * Ylitäyttö: suuri alijäähdytys ja pieni tulistus.
     */
    private fun chargeState(cop: CopCalculator.Result?): ChargeState {
        val superheat = cop?.superheatK ?: return ChargeState()
        val subcooling = cop.subcoolingK ?: return ChargeState()
        return ChargeState(
            undercharged = superheat > UNDERCHARGE_SUPERHEAT_K &&
                subcooling < UNDERCHARGE_SUBCOOLING_K,
            overcharged = subcooling > OVERCHARGE_SUBCOOLING_K &&
                superheat < OVERCHARGE_SUPERHEAT_K,
        )
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla (1 desimaali). */
    private fun f(value: Double): String =
        String.format(java.util.Locale("fi", "FI"), "%.1f", if (value.isFinite()) value else 0.0)

    /** Muotoilee luvun suomalaisella desimaalipilkulla (2 desimaalia). */
    private fun f2(value: Double): String =
        String.format(java.util.Locale("fi", "FI"), "%.2f", if (value.isFinite()) value else 0.0)
}
