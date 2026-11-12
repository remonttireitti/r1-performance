package fi.remonttireitti.r1.cop

import fi.remonttireitti.r1.compressor.Compressor
import fi.remonttireitti.r1.compressor.En12900

/**
 * Reaaliaikainen COP-laskenta.
 *
 * Kylmäteho lasketaan kylmäpiirin entalpiamuutoksesta ja jaetaan
 * sähkömittarilta mitatulla todellisella kulutusteholla:
 *
 *   Q_kylmä  = ṁ · (h₁ − h₄)
 *   COP      = Q_kylmä / P_sähkö
 *
 * jossa
 *   h₁ = entalpia kompressorin imupuolella (ylikuuma höyry)
 *   h₄ = entalpia höyrystimen ulos menevässä nesteessä (kylläinen neste)
 *   ṁ = kylmäaineen massavirta (kg/s) - COMPRESSORISTA
 *
 * Massavirta ei ole mitattavissa putkesta, vaan se määritetään
 * kompressorin tiedoista:
 *
 *  1. EN12900-kertoimet (valmistajan data): massavirta suoraan polynomista
 *     te:n ja tc:n funktiona. Tarkka menetelmä (Climacheck-taso).
 *  2. Yleistila: käyttäjä syöttää pyyhkäisytilavuuden, massavirta arvioidaan
 *     volumetrisen hyötysuhteen kautta. Sopii karkeaan COP-arvioon.
 *
 * Kaikki luvut ovat SI-yksiköissä (kg/s, kJ/kg, kW), joten COP on
 * yksikötön. Paineet tulevat baareina (gauge) ja muunnetaan absoluuttiseksi.
 */
class CopCalculator(private val properties: RefrigerantProperties) {

    /**
     * Kompressorin valinta laskennan lähteenä.
     *
     * @param compressor valmistajan tiedot (EN12900-kertoimilla tai pyyhkäisytilavuudella)
     * @param genericDisplacementM3h yleistilan pyyhkäisytilavuus (m3/h)
     * @param genericVolumetricEfficiency yleistilan volumetrinen hyötysuhde (0..1)
     */
    data class CompressorSetup(
        val compressor: Compressor? = null,
        val genericDisplacementM3h: Double? = null,
        val genericVolumetricEfficiency: Double = DEFAULT_VOLUMETRIC_EFFICIENCY,
    ) {
        val hasData: Boolean
            get() = compressor?.hasEn12900 == true ||
                (compressor != null && compressor.displacementM3h != null) ||
                (genericDisplacementM3h != null && genericDisplacementM3h > 0)

        companion object {
            /** Tyypillinen volumetrinen hyötysuhde yleistilassa. */
            const val DEFAULT_VOLUMETRIC_EFFICIENCY = 0.72
        }
    }

    /**
     * COP-laskennan tulos.
     *
     * @param coolingCapacityKw kylmäteho kylmäpiiristä (kW)
     * @param electricalPowerKw mitattu kulutusteho (kW)
     * @param cop hyötysuhde; null jos sähkötehoa ei ollut
     * @param compressorPowerKw valmistajan EN12900-teoreettinen kompressoriteho (kW)
     * @param warnings mahdolliset laskennan rajoitukset
     */
    data class Result(
        val coolingCapacityKw: Double?,
        val electricalPowerKw: Double?,
        val cop: Double?,
        val massFlowKgS: Double?,
        val suctionEnthalpyKjKg: Double?,
        val evaporatorOutletEnthalpyKjKg: Double?,
        val evaporationTempC: Double?,
        val condensingTempC: Double?,
        val superheatK: Double?,
        val subcoolingK: Double?,
        val compressorPowerKw: Double? = null,
        val massFlowSource: MassFlowSource = MassFlowSource.None,
        val warnings: List<String> = emptyList(),
    ) {
        /** Onko tulos käyttökelpoinen COP-lukemaksi. */
        val isValid: Boolean get() = cop != null && coolingCapacityKw != null

        /**
         * Teoreettisen ja mitatun kompressoritehon erotus.
         *
         * Kertoo kuinka hyvin mitattu sähköteho vastaa valmistajan mallia.
         * Suuri erotus viittaa esimerkiksi väärään kompressorivalintaan,
         * vuotoihin tai mittausvirheeseen.
         */
        val powerDeviation: Double?
            get() {
                val theoretical = compressorPowerKw ?: return null
                val measured = electricalPowerKw ?: return null
                if (theoretical <= 0.0) return null
                return (measured - theoretical) / theoretical
            }
    }

    /** Mistä massavirta saatiin. */
    enum class MassFlowSource {
        /** EN12900-kertoimet (valmistajan data). */
        En12900,

        /** Pyyhkäisytilavuus ja arvioitu volumetrinen hyötysuhde. */
        Generic,

        /** Massavirtaa ei voitu määrittää. */
        None,
    }

    /**
     * Laske COP annetusta mittausdatasta.
     *
     * @param fluid kylmäaine (esim. "R410A")
     * @param pLowBarG matalapaine (bar gauge)
     * @param pHighBarG korkeapaine (bar gauge)
     * @param tSuctionC imukaasun lämpötila (C)
     * @param tDischargeC paineistuuman lämpötila (C)
     * @param tLiquidC nestelinjan lämpötila (C)
     * @param setup kompressorin tiedot
     * @param electricalPowerKw sähkömittarin kulutusteho (kW)
     */
    fun calculate(
        fluid: String,
        pLowBarG: Double,
        pHighBarG: Double,
        tSuctionC: Double,
        tDischargeC: Double,
        tLiquidC: Double,
        setup: CompressorSetup,
        electricalPowerKw: Double?,
    ): Result {
        val warnings = mutableListOf<String>()
        val atmosphereBar = 1.01325

        val pSuctionBarAbs = pLowBarG + atmosphereBar
        val pDischargeBarAbs = pHighBarG + atmosphereBar

        val range = properties.pressureRange(fluid)
        if (pSuctionBarAbs !in range || pDischargeBarAbs !in range) {
            warnings += "Paine (${"%.2f".format(pSuctionBarAbs)}/${"%.2f".format(pDischargeBarAbs)} bar abs) " +
                "on kylmäaineen $fluid taulukon alueen ($range) ulkopuolella."
        }

        // Höyrystymis- ja lauhdumislämpötila kylläispisteistä.
        val tEvap = properties.saturationTemperature(fluid, pSuctionBarAbs, bubble = false)
        val tCond = properties.saturationTemperature(fluid, pDischargeBarAbs, bubble = true)

        val superheat = tSuctionC - tEvap
        val subcooling = tCond - tLiquidC

        if (superheat < 0) warnings += "Imukaasu ei ole ylikuuma (${"%.1f".format(superheat)} K) - tarkista paine ja lämpötila."
        if (subcooling < 0) warnings += "Nestelinjassa ei ole alijäähdytystä (${"%.1f".format(subcooling)} K)."

        // Entalpiat: h1 imupuolella (ylikuuma), h4 höyrystimen ulos (kylläinen neste).
        val h1 = properties.superheatedEnthalpy(fluid, pSuctionBarAbs, superheat)
        val h4 = properties.saturatedLiquidEnthalpy(fluid, pSuctionBarAbs)

        val pressureRatio = pDischargeBarAbs / pSuctionBarAbs
        val massFlowResult = resolveMassFlow(
            fluid = fluid,
            setup = setup,
            tEvap = tEvap,
            tCond = tCond,
            pSuctionBarAbs = pSuctionBarAbs,
            tSuctionC = tSuctionC,
            pressureRatio = pressureRatio,
        )
        warnings += massFlowResult.warnings

        val massFlow = massFlowResult.massFlowKgS
        val coolingCapacity = massFlow?.let { properties.refrigerationCapacity(it, h1, h4) }

        val cop = if (coolingCapacity != null && electricalPowerKw != null && electricalPowerKw > 0.0) {
            coolingCapacity / electricalPowerKw
        } else {
            if (electricalPowerKw == null) warnings += "Sähkötehoa ei ole mitattu - COP:ää ei voi laskea."
            if (electricalPowerKw != null && electricalPowerKw <= 0.0) warnings += "Sähköteho on nolla tai negatiivinen."
            null
        }

        return Result(
            coolingCapacityKw = coolingCapacity,
            electricalPowerKw = electricalPowerKw,
            cop = cop,
            massFlowKgS = massFlow,
            suctionEnthalpyKjKg = h1,
            evaporatorOutletEnthalpyKjKg = h4,
            evaporationTempC = tEvap,
            condensingTempC = tCond,
            superheatK = superheat,
            subcoolingK = subcooling,
            compressorPowerKw = massFlowResult.compressorPowerKw,
            massFlowSource = massFlowResult.source,
            warnings = warnings,
        )
    }

    /**
     * Määrittää kylmäaineen massavirran kompressorin tiedoista.
     */
    private fun resolveMassFlow(
        fluid: String,
        setup: CompressorSetup,
        tEvap: Double,
        tCond: Double,
        pSuctionBarAbs: Double,
        tSuctionC: Double,
        pressureRatio: Double,
    ): MassFlowResolution {
        val warnings = mutableListOf<String>()

        // 1) EN12900-kertoimet: tarkka menetelmä.
        val compressor = setup.compressor
        if (compressor != null && compressor.hasEn12900) {
            if (compressor.refrigerant != fluid) {
                warnings += "Kompressori ${compressor.displayName} on rekisteröity kylmäaineelle " +
                    "${compressor.refrigerant}, mutta mitataan ${fluid}."
            }
            val massFlowKgh = En12900.evaluate(compressor.massFlowCoefficients!!, tEvap, tCond)
            val powerKw = En12900.evaluate(compressor.powerCoefficients!!, tEvap, tCond)
            if (massFlowKgh != null && massFlowKgh > 0) {
                return MassFlowResolution(
                    massFlowKgS = massFlowKgh / 3600.0,
                    compressorPowerKw = powerKw,
                    source = MassFlowSource.En12900,
                    warnings = warnings,
                )
            }
            warnings += "EN12900-kertoimien arviointi ei onnistunut - käytetään yleistilaa."
        }

        // 2) Yleistila: pyyhkäisytilavuus + volumetrinen hyötysuhde.
        val displacement = setup.genericDisplacementM3h
            ?: compressor?.displacementM3h
            ?: return MassFlowResolution(
                massFlowKgS = null,
                compressorPowerKw = null,
                source = MassFlowSource.None,
                warnings = warnings + "Kompressorin pyyhkäisytilavuus puuttuu - massavirtaa ei voi määrittää.",
            )

        if (displacement <= 0) {
            return MassFlowResolution(
                massFlowKgS = null,
                compressorPowerKw = null,
                source = MassFlowSource.None,
                warnings = warnings + "Pyyhkäisytilavuus ei ole positiivinen.",
            )
        }

        // Imupuolen tiheys (ylikuuma höyry) -> tilavirran muunto massavirraksi.
        val dew = properties.saturationTemperature(fluid, pSuctionBarAbs, bubble = false)
        val suctionDensity = properties.superheatedDensity(fluid, pSuctionBarAbs, tSuctionC - dew)

        // Volumetrinen hyötysuhde: lasketaan painesuhteesta. Perustuu
        // hermeettisten kompressoreiden tyypilliseen riippuvuuteen; mitattu
        // painesuhde pienentää hyötysuhdetta.
        // Perusarvo tulee kompressorityypistä (scroll/rotaatio 0,90, mäntä/ruuvi
        // 0,80), kun tyyppi on tiedossa. Muuten käytetään käyttäjän valintaa tai
        // varovaisen arviota. Sama jako kuin verkkosovelluksessa.
        val typeNote = setup.compressor?.compressorType
            ?.let { "Kompressorityyppi $it. " }
            ?: "Kompressorityyppiä ei ole tiedossa, joten hyötysuhde on varovainen arvio. "
        val etaBase = setup.compressor?.takeIf { it.compressorType != null }?.volumetricEfficiency
            ?: setup.genericVolumetricEfficiency
        val etaV = effectiveVolumetricEfficiency(
            base = etaBase,
            pressureRatio = pressureRatio,
        )

        // m_dot = V_dot * eta_v * rho  (V_dot m3/s, rho kg/m3)
        val massFlowKgS = (displacement / 3600.0) * etaV * suctionDensity

        return MassFlowResolution(
            massFlowKgS = massFlowKgS,
            compressorPowerKw = null,
            source = MassFlowSource.Generic,
            warnings = warnings + "Massavirta on arvio " +
                "(pyyhkäisytilavuus ${"%.1f".format(displacement)} m3/h, hyötysuhde ${"%.2f".format(etaV)}). " +
                typeNote,
        )
    }

    /**
     * Tehollinen volumetrinen hyötysuhde painesuhteen perusteella.
     *
     * Perustuu hermeettisten kompressoreiden tyypilliseen käyttäytymiseen:
     * hyötysuhde pienenee painesuhteen kasvaessa. Kerroin 0,04 vastaa
     * noin 5 %:n hyötysuhdekatoa painesuhteen noustessa yhdellä yksiköllä
     * vertailupaineeseen nähden.
     */
    fun effectiveVolumetricEfficiency(base: Double, pressureRatio: Double): Double {
        val referenceRatio = 3.0
        val adjusted = base - 0.04 * (pressureRatio - referenceRatio)
        return adjusted.coerceIn(0.30, 0.98)
    }

    private data class MassFlowResolution(
        val massFlowKgS: Double?,
        val compressorPowerKw: Double?,
        val source: MassFlowSource,
        val warnings: List<String>,
    )
}
