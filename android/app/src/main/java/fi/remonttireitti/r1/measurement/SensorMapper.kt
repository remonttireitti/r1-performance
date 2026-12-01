package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser

/**
 * Muuntaa Testo Smart -kanavat mittausarvoiksi roolien perusteella.
 *
 * Jaettu molemmille sovellusversioille: moderni Compose-versio ja
 * Galaxy Tab 3 -legacyversio raportoivat näin samat luvut.
 */
object SensorMapper {

    /**
     * Rakentaa mittausarvot kanavista, rooleista ja mittauskohtien tiedoista.
     *
     * @param probes Testo Smart -anturit
     * @param roles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param ducts ilmanvirtauksen mittauskohtien tiedot (avain: `sarja#kanava`)
     * @param slots kanavakohtaiset mittauspaikat (avain: `sarja#kanava`, arvo: paikan tunnus)
     * @param plan mittauskokoonpano, jonka perusteella paikat avataan
     */
    fun map(
        probes: List<TestoLiveParser.ProbeChannel>,
        roles: Map<String, ProbeRole>,
        ducts: Map<String, AirDuct> = emptyMap(),
        slots: Map<String, String> = emptyMap(),
        plan: MeasurementPlan? = null,
    ): SensorSnapshot {
        var pLow: Double? = null
        var pHigh: Double? = null
        var vacuum: Double? = null
        var tSuction: Double? = null
        var tDischarge: Double? = null
        var tLiquid: Double? = null
        var tCoil: Double? = null
        var ilpIndoorCoilStart: Double? = null
        var ilpIndoorCoilEnd: Double? = null
        var tExpansionOut: Double? = null
        var evapCoil: Double? = null
        var condCoil: Double? = null
        var evapAirIn: Double? = null
        var evapAirOut: Double? = null
        var condAirIn: Double? = null
        var condAirOut: Double? = null
        var evapIn: Double? = null
        var evapOut: Double? = null
        var condIn: Double? = null
        var condOut: Double? = null
        var evapVelocity: Double? = null
        var condVelocity: Double? = null
        var evapFlow: Double? = null
        var condFlow: Double? = null
        var evapWater: Double? = null
        var condWater: Double? = null
        var humidity: Double? = null
        var dewPoint: Double? = null
        var evapAirInHumidity: Double? = null
        var evapAirOutHumidity: Double? = null
        var condAirInHumidity: Double? = null
        var condAirOutHumidity: Double? = null
        var evapAirInDewPoint: Double? = null
        var evapAirOutDewPoint: Double? = null
        var condAirInDewPoint: Double? = null
        var condAirOutDewPoint: Double? = null
        var power: Double? = null
        var electricalCurrent: Double? = null
        var electricalVoltage: Double? = null
        var electricalPowerFactor: Double? = null
        var battery: Double? = null

        for (probe in probes) {
            for (channel in probe.channels) {
                if (channel.isBattery) {
                    battery = battery ?: channel.value
                    continue
                }
                val value = channel.value ?: continue
                val key = TestoChannelKeys.key(probe.serial, channel.name)
                // Mittauspaikkaan sidotut kanavat käsitellään omana kohtanaan:
                // paikka määrää mittausavaimen, joten rooli ei riitä. Jos
                // sidonta on vanhentunut, kanava käytetään vanhalla tavalla.
                if (plan != null && slots[key]?.let { plan.slotById(it) } != null) continue
                val role = roles[key] ?: guessRole(probe, channel.name, channel.kind)
                    ?: continue

                when (role) {
                    ProbeRole.LowPressure -> pLow = value
                    ProbeRole.HighPressure -> pHigh = value
                    ProbeRole.VacuumPressure -> vacuum = value
                    ProbeRole.SuctionTemperature -> tSuction = value
                    ProbeRole.DischargeTemperature -> tDischarge = value
                    ProbeRole.LiquidTemperature -> tLiquid = value
                    ProbeRole.CoilTemperature -> tCoil = value
                    ProbeRole.IlpIndoorCoilStartTemperature -> ilpIndoorCoilStart = value
                    ProbeRole.IlpIndoorCoilEndTemperature -> ilpIndoorCoilEnd = value
                    ProbeRole.IlpOutdoorAmbientTemperature -> Unit // käsin syötettävä, ei anturikanava
                    ProbeRole.ExpansionOutTemperature -> tExpansionOut = value
                    ProbeRole.EvapCoilTemperature -> evapCoil = value
                    ProbeRole.CondCoilTemperature -> condCoil = value
                    ProbeRole.EvapAirInTemperature -> evapAirIn = value
                    ProbeRole.EvapAirOutTemperature -> evapAirOut = value
                    ProbeRole.CondAirInTemperature -> condAirIn = value
                    ProbeRole.CondAirOutTemperature -> condAirOut = value
                    ProbeRole.EvapInTemperature -> evapIn = value
                    ProbeRole.EvapOutTemperature -> evapOut = value
                    ProbeRole.CondInTemperature -> condIn = value
                    ProbeRole.CondOutTemperature -> condOut = value
                    ProbeRole.AirVelocity -> {
                        evapVelocity = value
                        // Ilman määrä lasketaan nopeudesta ja mittauskohtan
                        // poikkipinnasta, jos ne on annettu.
                        evapFlow = ducts[key]?.areaM2?.let {
                            AirflowCapacity.volumeFlowM3h(value, it)
                        }
                    }
                    ProbeRole.CondAirVelocity -> {
                        condVelocity = value
                        condFlow = ducts[key]?.areaM2?.let {
                            AirflowCapacity.volumeFlowM3h(value, it)
                        }
                    }
                    ProbeRole.AirVolumeFlow -> evapFlow = value
                    ProbeRole.CondAirVolumeFlow -> condFlow = value
                    // Nestevirtaus kanavat ovat m³/h, mutta nestevirtaus
                    // rooleissa käsitellään l/min.
                    ProbeRole.WaterFlow -> evapWater = value * 60.0
                    ProbeRole.CondWaterFlow -> condWater = value * 60.0
                    ProbeRole.Humidity -> humidity = value
                    ProbeRole.DewPoint -> dewPoint = value
                    ProbeRole.EvapAirInHumidity -> evapAirInHumidity = value
                    ProbeRole.EvapAirOutHumidity -> evapAirOutHumidity = value
                    ProbeRole.CondAirInHumidity -> condAirInHumidity = value
                    ProbeRole.CondAirOutHumidity -> condAirOutHumidity = value
                    ProbeRole.EvapAirInDewPoint -> evapAirInDewPoint = value
                    ProbeRole.EvapAirOutDewPoint -> evapAirOutDewPoint = value
                    ProbeRole.CondAirInDewPoint -> condAirInDewPoint = value
                    ProbeRole.CondAirOutDewPoint -> condAirOutDewPoint = value
                    ProbeRole.ElectricalPower -> power = value / 1000.0
                    ProbeRole.ElectricalCurrent -> electricalCurrent = value
                    ProbeRole.ElectricalVoltage -> electricalVoltage = value
                    ProbeRole.ElectricalPowerFactor -> electricalPowerFactor = value
                    ProbeRole.None -> Unit
                }
            }
        }

        // Mittauspaikkoihin sidotut kanavat: arvo omaan avaimelleen.
        // Ensimmäinen instanssi (index 1) täydentää myös perusarvon, koska
        // sen avain on sama kuin vanhassa yksipiirisessä kokoonpanossa.
        val slotValues = mutableMapOf<String, Double>()
        val firstInstance = mutableMapOf<String, Double>()
        if (plan != null) {
            for (probe in probes) {
                for (channel in probe.channels) {
                    if (channel.isBattery) continue
                    val value = channel.value ?: continue
                    val key = TestoChannelKeys.key(probe.serial, channel.name)
                    val slot = plan.slotById(slots[key] ?: continue) ?: continue
                    slotValues[slot.key] = value
                    if (slot.index == 1) firstInstance[slot.position] = value
                }
            }
        }

        return SensorSnapshot(
            pLowBarG = firstInstance["pressure_low"] ?: pLow,
            pHighBarG = firstInstance["pressure_high"] ?: pHigh,
            vacuumBarG = vacuum,
            tSuctionC = firstInstance["suction_line"] ?: tSuction,
            tDischargeC = firstInstance["discharge_line"] ?: tDischarge,
            tLiquidC = firstInstance["liquid_line"] ?: tLiquid,
            tCoilC = tCoil,
            ilpIndoorCoilStartC = ilpIndoorCoilStart,
            ilpIndoorCoilEndC = ilpIndoorCoilEnd,
            tExpansionOutC = tExpansionOut,
            evapCoilC = firstInstance["evap_coil"] ?: evapCoil,
            condCoilC = firstInstance["cond_coil"] ?: condCoil,
            evapAirInC = evapAirIn,
            evapAirOutC = evapAirOut,
            condAirInC = condAirIn,
            condAirOutC = condAirOut,
            evapInC = firstInstance["evap_in"] ?: evapIn,
            evapOutC = firstInstance["evap_out"] ?: evapOut,
            condInC = condIn,
            condOutC = condOut,
            evapAirVelocityMs = evapVelocity,
            condAirVelocityMs = condVelocity,
            evapAirFlowM3h = evapFlow,
            condAirFlowM3h = condFlow,
            evapWaterFlowLpm = evapWater,
            condWaterFlowLpm = condWater,
            humidityPct = humidity,
            dewPointC = dewPoint,
            evapAirInHumidityPct = evapAirInHumidity,
            evapAirOutHumidityPct = evapAirOutHumidity,
            condAirInHumidityPct = condAirInHumidity,
            condAirOutHumidityPct = condAirOutHumidity,
            evapAirInDewPointC = evapAirInDewPoint,
            evapAirOutDewPointC = evapAirOutDewPoint,
            condAirInDewPointC = condAirInDewPoint,
            condAirOutDewPointC = condAirOutDewPoint,
            electricalPowerKw = power,
            electricalCurrentA = electricalCurrent,
            electricalVoltageV = electricalVoltage,
            electricalPowerFactor = electricalPowerFactor,
            batteryPct = battery,
            slotValues = slotValues,
        )
    }

    /**
     * Arvaa kanavan roolin anturityypin perusteella.
     *
     * Painonanturit: 549i on korkeapaine, muut (ja alipainemittarit)
     * matalapaine. Lämpötilakanavat jätetään käyttäjän valittaviksi, koska
     * sama anturi voidaan asettaa mihin tahansa kylmäpiirin kohtaan.
     */
    fun guessRole(
        probe: TestoLiveParser.ProbeChannel,
        channelName: String,
        kind: ChannelKind,
    ): ProbeRole? = when (kind) {
        ChannelKind.Pressure -> when {
            channelName.contains("Vacuum", ignoreCase = true) -> ProbeRole.VacuumPressure
            probe.deviceId.contains("549") -> ProbeRole.HighPressure
            else -> ProbeRole.LowPressure
        }
        ChannelKind.Velocity -> ProbeRole.AirVelocity
        ChannelKind.VolumeFlow -> ProbeRole.AirVolumeFlow
        ChannelKind.Power -> ProbeRole.ElectricalPower
        ChannelKind.Current -> ProbeRole.ElectricalCurrent
        ChannelKind.Voltage -> ProbeRole.ElectricalVoltage
        ChannelKind.PowerFactor -> ProbeRole.ElectricalPowerFactor
        ChannelKind.Humidity -> ProbeRole.Humidity
        ChannelKind.DewPoint -> ProbeRole.DewPoint
        else -> null
    }
}
