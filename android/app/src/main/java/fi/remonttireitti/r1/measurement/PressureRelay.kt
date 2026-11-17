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
     * Yhdistää Teston ja ESP32:n paineet.
     *
     * Muut anturikentät säilyvät Teston lukemasta.
     */
    fun merge(
        testo: SensorSnapshot,
        configured: Set<ProbeRole>,
        source: PressureSource,
        espConnected: Boolean,
        espLowBarG: Double?,
        espHighBarG: Double?,
    ): Choice {
        val probesPresent = configured.isNotEmpty()
        val preferEsp = !probesPresent || source == PressureSource.Esp32
        val lowFromTesto = !preferEsp && ProbeRole.LowPressure in configured
        val highFromTesto = !preferEsp && ProbeRole.HighPressure in configured
        val low = if (lowFromTesto) testo.pLowBarG else if (espConnected) espLowBarG else null
        val high = if (highFromTesto) testo.pHighBarG else if (espConnected) espHighBarG else null
        return Choice(
            sensors = testo.copy(pLowBarG = low, pHighBarG = high),
            lowLabel = label(lowFromTesto, espConnected),
            highLabel = label(highFromTesto, espConnected),
        )
    }

    private fun label(fromTesto: Boolean, espConnected: Boolean): String = when {
        fromTesto -> PressureSource.Testo.label
        espConnected -> PressureSource.Esp32.label
        else -> ""
    }
}
