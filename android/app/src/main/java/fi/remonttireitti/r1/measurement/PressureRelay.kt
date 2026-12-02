package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser

/**
 * Painelukeman lähde.
 *
 * Testo on oletus, kun Testo-paineanturi on paikallaan. Ilman Testoa
 * lukema tulee ESP32:lta, vaikka lähteeksi olisi valittu Testo.
 */
enum class PressureSource(val label: String) {
    Testo("Testo"),
    Esp32("ESP32"),
    ;

    companion object {
        fun fromName(value: String?): PressureSource =
            entries.firstOrNull { it.name == value } ?: Testo
    }
}

/**
 * Valitsee matala- ja korkeapaineen Teston ja ESP32:n väliltä.
 *
 * Tabletti ei laske uutta analyysiä: se laittaa valitun baariluvun
 * samoihin kenttiin kuin Teston paine nyt (`p_low_barg`, `p_high_barg`).
 *
 * Kun Teston paineanturi on roolitettu kanavalle ja lähde on Testo,
 * käytetään Testoa. Kanava, jota Testo ei mittaa, täytetään ESP32:lla.
 * Jos yhtään Testo-paineanturia ei ole, tai lähteeksi on valittu ESP32,
 * molemmat kanavat tulevat ESP32:lta.
 */
object PressureRelay {

    /** Yhdistetty lukema ja mittaritaulun lähdeteksti. */
    data class Choice(
        val sensors: SensorSnapshot,
        val lowLabel: String,
        val highLabel: String,
        val suctionLabel: String = "",
        val dischargeLabel: String = "",
        val expansionLabel: String = "",
        val liquidLabel: String = "",
        val evapInLabel: String = "",
        val evapOutLabel: String = "",
        val condInLabel: String = "",
        val condOutLabel: String = "",
    )

    /**
     * Teston kanavat, jotka on sidottu matala- tai korkeapaineeseen.
     *
     * Selvä rooli voittaa arvauksen. Käyttäjän tyhjentämä rooli (`None`)
     * ei jää arvaukseksi.
     */
    fun configuredRoles(
        probes: List<TestoLiveParser.ProbeChannel>,
        roles: Map<String, ProbeRole>,
        slots: Map<String, String> = emptyMap(),
        plan: MeasurementPlan? = null,
    ): Set<ProbeRole> {
        val found = mutableSetOf<ProbeRole>()
        for (probe in probes) {
            for (channel in probe.channels) {
                if (channel.kind != ChannelKind.Pressure) continue
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                val slotRole = slots[key]?.let { id ->
                    plan?.slotById(id)?.let { MeasurementPositions.role(it.position) }
                }
                val role = slotRole
                    ?: roles[key]
                    ?: SensorMapper.guessRole(probe, channel.name, channel.kind)
                if (role == ProbeRole.LowPressure || role == ProbeRole.HighPressure) {
                    found.add(role)
                }
            }
        }
        return found
    }

    /**
     * Teston kanavat, jotka on sidottu imuputkeen, kuumakaasuun,
     * paisuntaventtiilin jälkeiseen tai nesteputken lämpötilaan.
     */
    fun configuredTemperatureRoles(
        probes: List<TestoLiveParser.ProbeChannel>,
        roles: Map<String, ProbeRole>,
        slots: Map<String, String> = emptyMap(),
        plan: MeasurementPlan? = null,
    ): Set<ProbeRole> {
        val wanted = setOf(
            ProbeRole.SuctionTemperature,
            ProbeRole.DischargeTemperature,
            ProbeRole.ExpansionOutTemperature,
            ProbeRole.LiquidTemperature,
            ProbeRole.EvapInTemperature,
            ProbeRole.EvapOutTemperature,
            ProbeRole.EvapAirInTemperature,
            ProbeRole.EvapAirOutTemperature,
            ProbeRole.CondInTemperature,
            ProbeRole.CondOutTemperature,
            ProbeRole.CondAirInTemperature,
            ProbeRole.CondAirOutTemperature,
        )
        val found = mutableSetOf<ProbeRole>()
        for (probe in probes) {
            for (channel in probe.channels) {
                if (channel.kind != ChannelKind.Temperature) continue
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                val slotRole = slots[key]?.let { id ->
                    plan?.slotById(id)?.let { MeasurementPositions.role(it.position) }
                }
                val role = slotRole
                    ?: roles[key]
                    ?: SensorMapper.guessRole(probe, channel.name, channel.kind)
                if (role != null && role in wanted) found.add(role)
            }
        }
        return found
    }

    /**
     * Yhdistää Teston ja ESP32:n paineet ja kylmäpiirin lämpötilat.
     *
     * Muut anturikentät säilyvät Teston lukemasta. Testoon sidottu
     * lämpötilakanava voittaa. Muuten käytetään ESP32:n lukemaa, jos se
     * on olemassa; puuttuva ESP32-lukema ei tyhjennä Teston arvoa.
     */
    fun merge(
        testo: SensorSnapshot,
        configured: Set<ProbeRole>,
        source: PressureSource,
        espConnected: Boolean,
        espLowBarG: Double?,
        espHighBarG: Double?,
        temperatureRoles: Set<ProbeRole> = emptySet(),
        espSuctionC: Double? = null,
        espDischargeC: Double? = null,
        espExpansionOutC: Double? = null,
        espLiquidC: Double? = null,
        espEvapInC: Double? = null,
        espEvapOutC: Double? = null,
        espCondInC: Double? = null,
        espCondOutC: Double? = null,
        espEvapAirInC: Double? = null,
        espEvapAirOutC: Double? = null,
        espCondAirInC: Double? = null,
        espCondAirOutC: Double? = null,
        espIlpIndoorCoilStartC: Double? = null,
        espIlpIndoorCoilEndC: Double? = null,
    ): Choice {
        val probesPresent = configured.isNotEmpty()
        val preferEsp = !probesPresent || source == PressureSource.Esp32
        val lowFromTesto = !preferEsp && ProbeRole.LowPressure in configured
        val highFromTesto = !preferEsp && ProbeRole.HighPressure in configured
        val low = if (lowFromTesto) testo.pLowBarG else if (espConnected) espLowBarG else null
        val high = if (highFromTesto) testo.pHighBarG else if (espConnected) espHighBarG else null
        val suction = pickTemp(
            ProbeRole.SuctionTemperature in temperatureRoles,
            testo.tSuctionC,
            espConnected,
            espSuctionC,
        )
        val discharge = pickTemp(
            ProbeRole.DischargeTemperature in temperatureRoles,
            testo.tDischargeC,
            espConnected,
            espDischargeC,
        )
        val expansion = pickTemp(
            ProbeRole.ExpansionOutTemperature in temperatureRoles,
            testo.tExpansionOutC,
            espConnected,
            espExpansionOutC,
        )
        val liquid = pickTemp(
            ProbeRole.LiquidTemperature in temperatureRoles,
            testo.tLiquidC,
            espConnected,
            espLiquidC,
        )
        val evapInFromTesto = ProbeRole.EvapInTemperature in temperatureRoles
        val evapOutFromTesto = ProbeRole.EvapOutTemperature in temperatureRoles
        val condInFromTesto = ProbeRole.CondInTemperature in temperatureRoles
        val condOutFromTesto = ProbeRole.CondOutTemperature in temperatureRoles
        val evapAirInFromTesto = ProbeRole.EvapAirInTemperature in temperatureRoles
        val evapAirOutFromTesto = ProbeRole.EvapAirOutTemperature in temperatureRoles
        val condAirInFromTesto = ProbeRole.CondAirInTemperature in temperatureRoles
        val condAirOutFromTesto = ProbeRole.CondAirOutTemperature in temperatureRoles
        val evapIn = pickTemp(evapInFromTesto, testo.evapInC, espConnected, espEvapInC)
        val evapOut = pickTemp(evapOutFromTesto, testo.evapOutC, espConnected, espEvapOutC)
        val condIn = pickTemp(condInFromTesto, testo.condInC, espConnected, espCondInC)
        val condOut = pickTemp(condOutFromTesto, testo.condOutC, espConnected, espCondOutC)
        val evapAirIn = pickTemp(evapAirInFromTesto, testo.evapAirInC, espConnected, espEvapAirInC)
        val evapAirOut = pickTemp(evapAirOutFromTesto, testo.evapAirOutC, espConnected, espEvapAirOutC)
        val condAirIn = pickTemp(condAirInFromTesto, testo.condAirInC, espConnected, espCondAirInC)
        val condAirOut = pickTemp(condAirOutFromTesto, testo.condAirOutC, espConnected, espCondAirOutC)
        val ilpCoilStart = pickTemp(ProbeRole.IlpIndoorCoilStartTemperature in temperatureRoles, testo.ilpIndoorCoilStartC, espConnected, espIlpIndoorCoilStartC)
        val ilpCoilEnd = pickTemp(ProbeRole.IlpIndoorCoilEndTemperature in temperatureRoles, testo.ilpIndoorCoilEndC, espConnected, espIlpIndoorCoilEndC)
        return Choice(
            sensors = testo.copy(
                pLowBarG = low,
                pHighBarG = high,
                tSuctionC = suction,
                tDischargeC = discharge,
                tExpansionOutC = expansion,
                tLiquidC = liquid,
                evapInC = evapIn,
                evapOutC = evapOut,
                condInC = condIn,
                condOutC = condOut,
                evapAirInC = evapAirIn,
                evapAirOutC = evapAirOut,
                condAirInC = condAirIn,
                condAirOutC = condAirOut,
                ilpIndoorCoilStartC = ilpCoilStart,
                ilpIndoorCoilEndC = ilpCoilEnd,
            ),
            lowLabel = label(lowFromTesto, espConnected),
            highLabel = label(highFromTesto, espConnected),
            suctionLabel = tempLabel(ProbeRole.SuctionTemperature in temperatureRoles, espConnected, espSuctionC),
            dischargeLabel = tempLabel(ProbeRole.DischargeTemperature in temperatureRoles, espConnected, espDischargeC),
            expansionLabel = tempLabel(ProbeRole.ExpansionOutTemperature in temperatureRoles, espConnected, espExpansionOutC),
            liquidLabel = tempLabel(ProbeRole.LiquidTemperature in temperatureRoles, espConnected, espLiquidC),
            evapInLabel = tempLabel(evapInFromTesto || evapAirInFromTesto, espConnected, espEvapInC ?: espEvapAirInC),
            evapOutLabel = tempLabel(evapOutFromTesto || evapAirOutFromTesto, espConnected, espEvapOutC ?: espEvapAirOutC),
            condInLabel = tempLabel(condInFromTesto || condAirInFromTesto, espConnected, espCondInC ?: espCondAirInC),
            condOutLabel = tempLabel(condOutFromTesto || condAirOutFromTesto, espConnected, espCondOutC ?: espCondAirOutC),
        )
    }

    /**
     * Lämpötilakanavan arvo.
     *
     * Sidottu Testo-kanava voittaa. Muuten ESP32 täyttää arvon, jos lukema
     * on olemassa. Puuttuva ESP32-lukema jättää Teston arvon ennalleen.
     */
    private fun pickTemp(
        fromTesto: Boolean,
        testoValue: Double?,
        espConnected: Boolean,
        espValue: Double?,
    ): Double? {
        if (fromTesto) return testoValue
        if (espConnected && espValue != null) return espValue
        return testoValue
    }

    private fun label(fromTesto: Boolean, espConnected: Boolean): String = when {
        fromTesto -> PressureSource.Testo.label
        espConnected -> PressureSource.Esp32.label
        else -> ""
    }

    private fun tempLabel(fromTesto: Boolean, espConnected: Boolean, espValue: Double?): String = when {
        fromTesto -> PressureSource.Testo.label
        espConnected && espValue != null -> PressureSource.Esp32.label
        else -> ""
    }
}
