package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.data.R1SideType
import fi.remonttireitti.r1.data.measuresHighPressure

/**
 * Mittausprojektin anturivaatimukset.
 *
 * Projektin kokoonpano määritellään web-käyttöliittymässä (laite, asiakas,
 * sähkömittaus ja vaiheet). Sen perusteella tiedetään, mitä antureita
 * mittauksen aloittamiseen tarvitaan: kylmäpiirin paine- ja lämpötila-
 * anturit aina, sähkömittari sähkömittauksen ollessa käytössä sekä lämpötila-
 * anturit sen mukaan, onko puolella vesi, ilma vai suora kylmäaine.
 *
 * Logiikka on sama kuin bc-smartappin verkkokäyttöliittymässä, jotta
 * tabletti näyttää saman vaatimuslistan kuin verkkosivusto.
 */
object ProjectRequirements {

    /**
     * Yksi vaadittu anturi.
     *
     * @param role anturin rooli
     * @param label käyttöliittymässä näytettävä nimi
     */
    data class Requirement(
        /** Anturin rooli. */
        val role: ProbeRole,
        /** Anturin nimi. */
        val label: String,
    )

    /** Aina vaadittavat kylmäpiirin anturit (paineet ja lämpötilat COP-laskentaan). */
    private val CORE_ROLES = listOf(
        ProbeRole.LowPressure to "Matalapaine",
        ProbeRole.HighPressure to "Korkeapaine",
        ProbeRole.SuctionTemperature to "Imuputken lämpötila",
        ProbeRole.DischargeTemperature to "Kuumakaasun lämpötila",
        ProbeRole.LiquidTemperature to "Nestelinjan lämpötila",
    )

    /**
     * Roolit, jotka eivät kuulu ILP:n mittaukseen.
     *
     * ILP:n sisäyksikön kenno on ilma-ilmalämpöpumpussa ilman lämpötila-
     * anturia, joten kennon T7/T8 eivät ole ILP:n rooleja. Muille
     * laitetyypeille roolit ovat normaaleja valintoja.
     */
    val ILP_EXCLUDED_ROLES: Set<ProbeRole> = setOf(
        ProbeRole.IlpIndoorCoilStartTemperature,
        ProbeRole.IlpIndoorCoilEndTemperature,
    )

    /**
     * Suodattaa projektille sopimattomat roolit kanavakohtaisista rooleista.
     *
     * ILP-projektissa kennon T7/T8 jätetään pois, jotta vanhempikin
     * tallennettu roolivalinta ei tuota ILP:lle kennon lämpötilaa. Muille
     * laitetyypeille roolit jäävät sellaisiksi kuin ne on tallennettu.
     *
     * @param project mittausprojekti
     * @param roles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @return projektille sopivat roolit
     */
    fun forProject(project: R1Project?, roles: Map<String, ProbeRole>): Map<String, ProbeRole> {
        if (project?.equipmentType != "air_to_air_hp") return roles
        return roles.filterValues { it !in ILP_EXCLUDED_ROLES }
    }

    /**
     * Projektin vaatimat anturit.
     *
     * Korkeapaine vaaditaan vain, kun se mitataan: ilmalämpöpumpuissa se jää
     * usein mittaamatta, eikä sen puuttuminen estä lämpötehon laskentaa.
     *
     * @param project mittausprojekti
     */
    fun required(project: R1Project): List<Requirement> {
        if (project.equipmentType == "air_to_air_hp") {
            return buildList {
                add(Requirement(ProbeRole.LowPressure, "P1 · imupaine / lämmityksessä korkeapaine"))
                if (project.measuresHighPressure()) add(Requirement(ProbeRole.HighPressure, "P2 · toinen paine"))
                add(Requirement(ProbeRole.SuctionTemperature, "T1 · paksu kylmäaineputki"))
                add(Requirement(ProbeRole.ExpansionOutTemperature, "T2 · ohut kylmäaineputki"))
                add(Requirement(ProbeRole.LiquidTemperature, "T3 · ulkoyksikön kenno"))
                add(Requirement(ProbeRole.DischargeTemperature, "T4 · ulkoyksikön puhallus"))
                add(Requirement(ProbeRole.EvapAirInTemperature, "T5 · sisäyksikön imu"))
                add(Requirement(ProbeRole.EvapAirOutTemperature, "T6 · sisäyksikön puhallus"))
                add(Requirement(ProbeRole.ElectricalPower, "Sähkömittari"))
            }
        }
        val result = CORE_ROLES
            .filter { it.first != ProbeRole.HighPressure || project.measuresHighPressure() }
            .map { Requirement(it.first, it.second) }
            .toMutableList()
        // Sähkömittaus on aina osa mittauskokoonpanoa.
        result += Requirement(ProbeRole.ElectricalPower, "Sähkömittari")
        result += sideRequirements(
            side = R1SideType.fromValue(project.evapSideType),
            isEvap = true,
            label = "Imupuoli",
        )
        result += sideRequirements(
            side = R1SideType.fromValue(project.condSideType),
            isEvap = false,
            label = "Lauhdutuspuoli",
        )
        return result
    }

    /**
     * Anturit, jotka vielä puuttuvat.
     *
     * Anturi on kunnossa, kun sille on määritetty rooli ja siinä näkyy
     * arvo. Pelkkä rooli ei riitä: arvo kertoo, että anturi on oikeasti
     * paikallaan ja toimii.
     *
     * @param project mittausprojekti
     * @param channelRoles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param sensors viimeisin anturilukema
     */
    fun missing(
        project: R1Project,
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
    ): List<Requirement> {
        // ILP:n P1/P2 ja keskusyksikön T1–T4 tulevat suoraan R1-laitteesta,
        // eivät Testo-kanavien rooliluettelosta. Niiden olemassaolo ratkaistaan
        // viimeisimmästä fyysisestä lukemasta.
        if (project.equipmentType == "air_to_air_hp") {
            return required(project).filter { valueOf(it.role, sensors) == null }
        }
        val assigned = channelRoles.values.toSet()
        return required(project).filter { requirement ->
            requirement.role !in assigned || valueOf(requirement.role, sensors) == null
        }
    }

    /**
     * Onko mittauksen aloittamiseen kaikki tarvittava paikallaan.
     *
     * @param project mittausprojekti
     * @param channelRoles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param sensors viimeisin anturilukema
     */
    fun ready(
        project: R1Project,
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
    ): Boolean = missing(project, channelRoles, sensors).isEmpty()

    /**
     * Mittauspaikat, joista ei ole arvoa.
     *
     * Monipisteisessä kokoonpanossa mitattavat paikat tulevat
     * verkkokäyttöliittymän määritellystä kokoonpanosta, joten puuttuvat
     * paikat lasketaan niiden joukosta eikä roolien mukaan.
     *
     * @param plan mittauskokoonpano
     * @param sensors viimeisin anturilukema
     */
    fun missingSlots(
        plan: MeasurementPlan,
        sensors: SensorSnapshot,
    ): List<MeasurementSlot> = plan.slots.filter { slotValue(it, sensors) == null }

    /**
     * Anturin arvo viimeisestä mittauksesta.
     *
     * @param role anturin rooli
     * @param sensors viimeisin anturilukema
     */
    private fun valueOf(role: ProbeRole, sensors: SensorSnapshot): Double? = when (role) {
        ProbeRole.ElectricalPower -> sensors.electricalPowerKw
        ProbeRole.ElectricalCurrent -> sensors.electricalCurrentA
        ProbeRole.ElectricalVoltage -> sensors.electricalVoltageV
        ProbeRole.ElectricalPowerFactor -> sensors.electricalPowerFactor
        else -> SensorStatus.valueOf(role, sensors)
    }

    /**
     * Puolen lämpötila-anturit.
     *
     * @param side puolen väliaine
     * @param isEvap true, kun kyseessä on imupuoli
     * @param label puolen nimi
     */
    private fun sideRequirements(
        side: R1SideType,
        isEvap: Boolean,
        label: String,
    ): List<Requirement> = when (side) {
        R1SideType.Air -> if (isEvap) {
            listOf(
                Requirement(ProbeRole.EvapAirInTemperature, "$label: ilma sisään"),
                Requirement(ProbeRole.EvapAirOutTemperature, "$label: ilma ulos"),
            )
        } else {
            listOf(
                Requirement(ProbeRole.CondAirInTemperature, "$label: ilma sisään"),
                Requirement(ProbeRole.CondAirOutTemperature, "$label: ilma ulos"),
            )
        }
        R1SideType.Water, R1SideType.Glycol, R1SideType.Brine -> if (isEvap) {
            listOf(
                Requirement(ProbeRole.EvapInTemperature, "$label: neste sisään"),
                Requirement(ProbeRole.EvapOutTemperature, "$label: neste ulos"),
            )
        } else {
            listOf(
                Requirement(ProbeRole.CondInTemperature, "$label: neste sisään"),
                Requirement(ProbeRole.CondOutTemperature, "$label: neste ulos"),
            )
        }
        R1SideType.Direct -> emptyList()
    }

    /**
     * Saako rooli näkyä anturivalikossa tämän väliaineen mukaan.
     *
     * Suora kylmäaine piilottaa puolen väliaineen tulo- ja lähtölämpötilat.
     * Neste- tai ilmakanavat näkyvät vain, kun puolen väliaine on se.
     * Ilman projektia kaikki roolit jäävät valittaviksi.
     *
     * ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät ole
     * ILP-projektin rooleja. Muille laitetyypeille ne näkyvät normaalisti.
     *
     * @param role rooli
     * @param evap imupuolen väliaine
     * @param cond lauhdutuspuolen väliaine
     * @param isIlp onko kyseessä ILP-projekti
     */
    fun allowsRole(
        role: ProbeRole,
        evap: R1SideType?,
        cond: R1SideType?,
        isIlp: Boolean = false,
    ): Boolean {
        if (role == ProbeRole.IlpOutdoorAmbientTemperature) return false
        if (isIlp && role in ILP_EXCLUDED_ROLES) return false
        if (evap == null || cond == null) return true
        return when (role) {
            ProbeRole.EvapInTemperature, ProbeRole.EvapOutTemperature -> mediumInOutIsLiquid(evap)
            ProbeRole.EvapAirInTemperature, ProbeRole.EvapAirOutTemperature -> mediumInOutIsAir(evap)
            ProbeRole.CondInTemperature, ProbeRole.CondOutTemperature -> mediumInOutIsLiquid(cond)
            ProbeRole.CondAirInTemperature, ProbeRole.CondAirOutTemperature -> mediumInOutIsAir(cond)
            else -> true
        }
    }

    /** Neste-, vesi- tai keruupuolen tulo/lähtö. */
    fun mediumInOutIsLiquid(side: R1SideType): Boolean =
        side == R1SideType.Water || side == R1SideType.Glycol || side == R1SideType.Brine

    /** Ilmapuolen tulo/lähtö. Suora kylmäaine ei ole ilmamittaus. */
    fun mediumInOutIsAir(side: R1SideType): Boolean = side == R1SideType.Air
}
