package fi.remonttireitti.r1.measurement

/**
 * Anturien tila bc-smartappille.
 *
 * Verkkosivun R1-terminaali näyttää anturikortit (paineanturit, kylmäaineen
 * lämpötila-anturit, veden ja ilman lämpötila-anturit sekä sähkömittarin).
 * Tiedot eivät tule laitteen ohjelmistosta, vaan laite lähettää ne mittauspaketeissa,
 * joten lasketaan ne täältä: käyttäjä on määritellyt kanavien roolit ja laite
 * kertoo mitä arvoja kanavilla on.
 *
 * Kentät ovat samoja joita verkko-UI odottaa:
 * `_status_pressure_connected` / `_status_pressure_total`,
 * `_status_refrigerant_temp_connected` / `_status_refrigerant_temp_total`,
 * `_status_water_temp_connected` / `_status_water_temp_total`,
 * `_status_air_temp_connected` / `_status_air_temp_total`,
 * `_status_electrical_connected` ja `_status_electrical_enabled`.
 */
object SensorStatus {

    /** Kylmäaineen paineanturit. Alipaine (tyhjennys) ei kuulu tähän. */
    val pressureRoles: List<ProbeRole> = listOf(
        ProbeRole.LowPressure,
        ProbeRole.HighPressure,
    )

    /** Kylmäaineen lämpötila-anturit. */
    val refrigerantTempRoles: List<ProbeRole> = listOf(
        ProbeRole.SuctionTemperature,
        ProbeRole.DischargeTemperature,
        ProbeRole.LiquidTemperature,
        ProbeRole.ExpansionOutTemperature,
    )

    /** Veden lämpötila-anturit (höyrystin ja lauhdutin). */
    val waterTempRoles: List<ProbeRole> = listOf(
        ProbeRole.EvapInTemperature,
        ProbeRole.EvapOutTemperature,
        ProbeRole.CondInTemperature,
        ProbeRole.CondOutTemperature,
    )

    /** Ilman lämpötila-anturit (höyrystin ja lauhdutin). */
    val airTempRoles: List<ProbeRole> = listOf(
        ProbeRole.EvapAirInTemperature,
        ProbeRole.EvapAirOutTemperature,
        ProbeRole.CondAirInTemperature,
        ProbeRole.CondAirOutTemperature,
    )

    /** Sähkömittarin roolit (teho, virta, jännite, tehokerroin). */
    val electricalRoles: List<ProbeRole> = listOf(
        ProbeRole.ElectricalPower,
        ProbeRole.ElectricalCurrent,
        ProbeRole.ElectricalVoltage,
        ProbeRole.ElectricalPowerFactor,
    )

    /**
     * Onko sähkömittari yhdistetty.
     *
     * Yhteys ratkeaa anturista, ei tehosta: Testo voi antaa vain vaihevirran,
     * jolloin kokonaistehoa ei voi laskea, mutta mittari on silti kytketty.
     *
     * @param channelRoles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param sensors viimeisin anturilukema
     */
    fun electricalConnected(
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
    ): Boolean {
        if (channelRoles.values.none { it in electricalRoles }) return false
        return sensors.electricalPowerKw != null ||
            sensors.electricalCurrentA != null ||
            sensors.electricalVoltageV != null ||
            sensors.electricalPowerFactor != null
    }

    /**
     * Laskee anturien tilan mittauspaketin payload-kentiksi.
     *
     * "connected" on niiden kanavien määrä, joissa on tällä hetkellä arvo,
     * "total" kaikkien sille ryhmälle roolitettujen kanavien määrä. Jos
     * yhtään kanavaa ei ole roolitettu, total on 0 – verkko-UI näyttää silloin
     * "Ei liitetty", ei väärää "ei yhdistetty" -tilaa.
     *
     * @param channelRoles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param sensors viimeisin anturilukema
     * @param electricalConnected onko sähkömittari yhteydessä
     * @param electricalEnabled onko sähkömittaus käytössä
     * @return payload-kentät
     */
    fun buildStatusFields(
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
        electricalConnected: Boolean,
        electricalEnabled: Boolean,
        ilp: Boolean = false,
        heatingMode: Boolean = false,
    ): Map<String, Double?> = buildMap {
        if (ilp) {
            // ILP:n keskusyksikössä on aina kaksi paine- ja neljä kylmäaineen
            // lämpötilakanavaa. Etäyksiköt ovat erillinen ryhmä: 2 LoRa-solmua,
            // kummassakin 2 PT1000-kanavaa.
            put("_status_pressure_connected", listOf(sensors.pLowBarG, sensors.pHighBarG).count { it != null }.toDouble())
            put("_status_pressure_total", 2.0)
            put("_status_refrigerant_temp_connected", listOf(sensors.tSuctionC, sensors.tDischargeC, sensors.tExpansionOutC, sensors.tLiquidC).count { it != null }.toDouble())
            put("_status_refrigerant_temp_total", 4.0)
            // T5/T6 pysyvät sisäyksikössä: jäähdytyksellä ne ovat höyrystimen
            // ja lämmityksellä lauhduttimen ilmapisteet. T7/T8 ovat sisäkennon
            // alku ja loppu kummassakin tilassa.
            val indoorAir = if (heatingMode) {
                listOf(sensors.condAirInC, sensors.condAirOutC)
            } else {
                listOf(sensors.evapAirInC, sensors.evapAirOutC)
            }
            val lora = indoorAir + listOf(sensors.ilpIndoorCoilStartC, sensors.ilpIndoorCoilEndC)
            put("_status_lora_temp_connected", lora.count { it != null }.toDouble())
            put("_status_lora_temp_total", 4.0)
            put("_status_lora_unit_connected", listOf(
                sensors.ilpIndoorCoilStartC != null || sensors.ilpIndoorCoilEndC != null,
                indoorAir.any { it != null },
            ).count { it }.toDouble())
            put("_status_lora_unit_total", 2.0)
        } else {
        val pressure = countRoles(channelRoles, sensors, pressureRoles)
        val refrigerantTemps = countRoles(channelRoles, sensors, refrigerantTempRoles)
        val waterTemps = countRoles(channelRoles, sensors, waterTempRoles)
        val airTemps = countRoles(channelRoles, sensors, airTempRoles)

        // Ryhmä, johon ei ole roolitettu yhtään kanavaa, jätetään kokonaan
        // pois. Verkko-UI näyttää silloin "Ei anturitietoa" eikä väärää
        // "Ei käytössä" -tilaa, joka tarkoittaisi ettei kyseistä antureista
        // ole ollut kyseessä lainkaan.
        if (pressure.second > 0) {
            put("_status_pressure_connected", pressure.first.toDouble())
            put("_status_pressure_total", pressure.second.toDouble())
        }
        if (refrigerantTemps.second > 0) {
            put("_status_refrigerant_temp_connected", refrigerantTemps.first.toDouble())
            put("_status_refrigerant_temp_total", refrigerantTemps.second.toDouble())
        }
        if (waterTemps.second > 0) {
            put("_status_water_temp_connected", waterTemps.first.toDouble())
            put("_status_water_temp_total", waterTemps.second.toDouble())
        }
        if (airTemps.second > 0) {
            put("_status_air_temp_connected", airTemps.first.toDouble())
            put("_status_air_temp_total", airTemps.second.toDouble())
        }
        }

        // Sähkömittarin tila lähetetään aina: verkko-UI näyttää "Ei käytössä",
        // kun mittausta ei ole käytössä, ja "Ei yhdistetty", kun mittari on
        // odotettu mutta ei vastaa.
        put("_status_electrical_connected", if (electricalConnected) 1.0 else 0.0)
        put("_status_electrical_enabled", if (electricalEnabled) 1.0 else 0.0)
    }

    /**
     * Laskee yhden anturiryhmän yhdistyneet ja kokonaismäärän.
     *
     * @return (yhdistyneet, kokonaismäärä)
     */
    fun countRoles(
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
        roles: List<ProbeRole>,
    ): Pair<Int, Int> {
        var connected = 0
        var total = 0
        for (role in channelRoles.values) {
            if (role !in roles) continue
            total += 1
            if (valueOf(role, sensors) != null) connected += 1
        }
        return connected to total
    }

    /**
     * Roolin arvo viimeisestä mittauksesta.
     *
     * @param role kanavan rooli
     * @param sensors viimeisin anturilukema
     * @return arvo tai null, jos kanavalla ei ole arvoa
     */
    fun valueOf(role: ProbeRole, sensors: SensorSnapshot): Double? = when (role) {
        ProbeRole.LowPressure -> sensors.pLowBarG
        ProbeRole.HighPressure -> sensors.pHighBarG
        ProbeRole.SuctionTemperature -> sensors.tSuctionC
        ProbeRole.DischargeTemperature -> sensors.tDischargeC
        ProbeRole.LiquidTemperature -> sensors.tLiquidC
        ProbeRole.CoilTemperature -> sensors.tCoilC
        ProbeRole.IlpIndoorCoilStartTemperature -> sensors.ilpIndoorCoilStartC
        ProbeRole.IlpIndoorCoilEndTemperature -> sensors.ilpIndoorCoilEndC
        ProbeRole.IlpOutdoorAmbientTemperature -> sensors.ilpOutdoorAmbientC
        ProbeRole.EvapAirInTemperature -> sensors.evapAirInC
        ProbeRole.EvapAirOutTemperature -> sensors.evapAirOutC
        ProbeRole.CondAirInTemperature -> sensors.condAirInC
        ProbeRole.CondAirOutTemperature -> sensors.condAirOutC
        ProbeRole.EvapInTemperature -> sensors.evapInC
        ProbeRole.EvapOutTemperature -> sensors.evapOutC
        ProbeRole.CondInTemperature -> sensors.condInC
        ProbeRole.CondOutTemperature -> sensors.condOutC
        ProbeRole.AirVelocity -> sensors.evapAirVelocityMs
        ProbeRole.CondAirVelocity -> sensors.condAirVelocityMs
        ProbeRole.AirVolumeFlow -> sensors.evapAirFlowM3h
        ProbeRole.CondAirVolumeFlow -> sensors.condAirFlowM3h
        ProbeRole.WaterFlow -> sensors.evapWaterFlowLpm
        ProbeRole.CondWaterFlow -> sensors.condWaterFlowLpm
        ProbeRole.Humidity -> sensors.humidityPct
        ProbeRole.DewPoint -> sensors.dewPointC
        ProbeRole.EvapAirInHumidity -> sensors.evapAirInHumidityPct
        ProbeRole.EvapAirOutHumidity -> sensors.evapAirOutHumidityPct
        ProbeRole.CondAirInHumidity -> sensors.condAirInHumidityPct
        ProbeRole.CondAirOutHumidity -> sensors.condAirOutHumidityPct
        ProbeRole.EvapAirInDewPoint -> sensors.evapAirInDewPointC
        ProbeRole.EvapAirOutDewPoint -> sensors.evapAirOutDewPointC
        ProbeRole.CondAirInDewPoint -> sensors.condAirInDewPointC
        ProbeRole.CondAirOutDewPoint -> sensors.condAirOutDewPointC
        else -> null
    }
}
