package fi.remonttireitti.r1.power

import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * ESP32:n UDP-viestit portissa 47811.
 *
 * Sähkömittarin kentät (`p`, `tp`, `p1`…`e`) säilyvät ennallaan. Paine
 * on lisäkenttiä, joten vanha tehopaketti jäsentyy kuten ennenkin ja
 * painepaketti ei keksi nollatehoa.
 *
 * Nollauskomento lähetetään siihen osoitteeseen ja porttiin, josta
 * painepaketti saapui:
 * `{"cmd":"zero","t":<unix-sekunnit>}`
 */
object Esp32Protocol {

    private val json = Json { ignoreUnknownKeys = true }

    /** Yksi datagrammi: teho, paine tai molemmat. */
    data class Telemetry(
        val electrical: ThreePhaseElectrical?,
        val pressure: Esp32Pressure?,
    )

    /**
     * ESP32-paineanturin lukema.
     *
     * @param lowBarG matalapaine, bar(g); null kun kanava on vialla
     * @param highBarG korkeapaine, bar(g)
     * @param supplyVolts anturien syöttöjännite, V
     * @param zeroed onko ilmanpainenollaus tallennettu
     * @param zeroAtEpochSeconds nollauksen ajanhetki, unix-sekunteina
     * @param tSuctionC imuputken lämpötila, °C; null kun anturi on vialla tai irti
     * @param tDischargeC kuumakaasun lämpötila, °C
     * @param tExpansionOutC lämpötila paisuntaventtiilin jälkeen, °C
     * @param tLiquidC nesteputken lämpötila, °C
     * @param tEvapInC höyrystimen väliaine sisään, °C
     * @param tEvapOutC höyrystimen väliaine ulos, °C
     * @param tCondInC lauhduttimen väliaine sisään, °C
     * @param tCondOutC lauhduttimen väliaine ulos, °C
     * @param receivedAtMillis milloin tabletti vastaanotti paketin
     */
    data class Esp32Pressure(
        val lowBarG: Double?,
        val highBarG: Double?,
        val supplyVolts: Double?,
        val ratioLow: Double?,
        val ratioHigh: Double?,
        val lowFault: Boolean,
        val highFault: Boolean,
        val supplyFault: Boolean,
        val offsetLowBar: Double?,
        val offsetHighBar: Double?,
        val zeroed: Boolean,
        val zeroAtEpochSeconds: Long?,
        val tSuctionC: Double? = null,
        val tDischargeC: Double? = null,
        val tExpansionOutC: Double? = null,
        val tLiquidC: Double? = null,
        val tEvapInC: Double? = null,
        val tEvapOutC: Double? = null,
        val tCondInC: Double? = null,
        val tCondOutC: Double? = null,
        val receivedAtMillis: Long = 0L,
    ) {
        /** Matalapaine vain, jos kanava ja syöttö ovat kunnossa. */
        val usableLowBarG: Double? get() = if (lowFault || supplyFault) null else lowBarG

        /** Korkeapaine vain, jos kanava ja syöttö ovat kunnossa. */
        val usableHighBarG: Double? get() = if (highFault || supplyFault) null else highBarG
    }

    /** Nollauskomennon kuittaus. */
    data class ZeroAck(
        val ok: Boolean,
        val error: String?,
        val offsetLowBar: Double?,
        val offsetHighBar: Double?,
        val zeroAtEpochSeconds: Long?,
    ) {
        /** Anturi ei ollut ilmanpaineessa, tai lukema oli viallinen. */
        val rejected: Boolean get() = !ok && error == ERR_PRESSURE
    }

    /**
     * Jäsentää tabletille saapuvan datagrammin.
     *
     * @return null, jos viesti ei ole JSON-objekti
     */
    fun parseTelemetry(body: String): Telemetry? {
        val obj = parseObject(body) ?: return null
        return Telemetry(
            electrical = if (obj.containsKey("p") || obj.containsKey("tp")) electrical(obj) else null,
            pressure = if (hasPressure(obj)) pressure(obj) else null,
        )
    }

    /** Nollauskomento ESP32:lle. `t` on tabletin kello, koska ESP32:lla ei ole NTP:tä. */
    fun zeroCommand(unixSeconds: Long): String = """{"cmd":"$CMD_ZERO","t":$unixSeconds}"""

    /**
     * Jäsentää nollauksen kuittauksen.
     *
     * Telemetriapaketti ei ole kuittaus, vaikka siinä olisi `zeroed`.
     */
    fun parseZeroAck(body: String): ZeroAck? {
        val obj = parseObject(body) ?: return null
        val cmd = text(obj, "cmd") ?: return null
        if (cmd != CMD_ZERO) return null
        if (!obj.containsKey("ok")) return null
        val zeroAt = number(obj, "zero_at")?.toLong()
        return ZeroAck(
            ok = flag(obj, "ok"),
            error = text(obj, "err"),
            offsetLowBar = number(obj, "offset_low"),
            offsetHighBar = number(obj, "offset_high"),
            zeroAtEpochSeconds = zeroAt?.takeIf { it > 0L },
        )
    }

    private fun hasPressure(obj: JsonObject): Boolean =
        PRESSURE_KEYS.any { obj.containsKey(it) }

    private fun electrical(obj: JsonObject): ThreePhaseElectrical {
        val p = number(obj, "p") ?: 0.0
        val total = if (obj.containsKey("tp")) number(obj, "tp") ?: 0.0 else p
        return ThreePhaseElectrical(
            powerKw = total,
            totalPowerKw = total,
            powerL1Kw = number(obj, "p1") ?: 0.0,
            powerL2Kw = number(obj, "p2") ?: 0.0,
            powerL3Kw = number(obj, "p3") ?: 0.0,
            voltageL1 = number(obj, "u1") ?: 0.0,
            voltageL2 = number(obj, "u2") ?: 0.0,
            voltageL3 = number(obj, "u3") ?: 0.0,
            currentL1 = number(obj, "i1") ?: 0.0,
            currentL2 = number(obj, "i2") ?: 0.0,
            currentL3 = number(obj, "i3") ?: 0.0,
            powerFactorL1 = number(obj, "pf1") ?: 0.0,
            powerFactorL2 = number(obj, "pf2") ?: 0.0,
            powerFactorL3 = number(obj, "pf3") ?: 0.0,
            energyWh = number(obj, "e") ?: 0.0,
        )
    }

    private fun pressure(obj: JsonObject): Esp32Pressure {
        val lowFault = flag(obj, "fault_low")
        val highFault = flag(obj, "fault_high")
        val supplyFault = flag(obj, "fault_supply")
        val offsetLow = number(obj, "offset_low")
        val offsetHigh = number(obj, "offset_high")
        val ratioLow = number(obj, "ratio_low")
        val ratioHigh = number(obj, "ratio_high")
        val zeroAt = number(obj, "zero_at")?.toLong()?.takeIf { it > 0L }
        return Esp32Pressure(
            lowBarG = channelBar(obj, "p_low", ratioLow, offsetLow, lowFault || supplyFault),
            highBarG = channelBar(obj, "p_high", ratioHigh, offsetHigh, highFault || supplyFault),
            supplyVolts = number(obj, "v_supply"),
            ratioLow = ratioLow,
            ratioHigh = ratioHigh,
            lowFault = lowFault,
            highFault = highFault,
            supplyFault = supplyFault,
            offsetLowBar = offsetLow,
            offsetHighBar = offsetHigh,
            zeroed = flag(obj, "zeroed"),
            zeroAtEpochSeconds = zeroAt,
            tSuctionC = number(obj, "t_suction"),
            tDischargeC = number(obj, "t_discharge"),
            tExpansionOutC = number(obj, "t_expansion"),
            tLiquidC = number(obj, "t_liquid"),
            tEvapInC = number(obj, "t_evap_in"),
            tEvapOutC = number(obj, "t_evap_out"),
            tCondInC = number(obj, "t_cond_in"),
            tCondOutC = number(obj, "t_cond_out"),
        )
    }

    /**
     * Kanavan paine.
     *
     * Firmware lähettää valmiin baariluvun. Jos se puuttuu mutta suhde on
     * mukana eikä kanava ole vialla, luku lasketaan samalla kaavalla.
     */
    private fun channelBar(
        obj: JsonObject,
        key: String,
        ratio: Double?,
        offset: Double?,
        fault: Boolean,
    ): Double? {
        if (fault) return null
        number(obj, key)?.let { return it }
        if (ratio == null) return null
        return RatiometricPressure.barFromRatio(ratio, offsetBar = offset ?: 0.0)
    }

    private fun parseObject(body: String): JsonObject? = runCatching {
        json.parseToJsonElement(body).jsonObject
    }.getOrNull()

    private fun number(obj: JsonObject, key: String): Double? {
        val value = obj[key] ?: return null
        if (value is JsonNull) return null
        val primitive = value as? JsonPrimitive ?: return null
        return primitive.content.toDoubleOrNull()
    }

    private fun text(obj: JsonObject, key: String): String? {
        val value = obj[key] ?: return null
        if (value is JsonNull) return null
        val primitive = value as? JsonPrimitive ?: return null
        return primitive.content.takeIf { it.isNotBlank() }
    }

    private fun flag(obj: JsonObject, key: String): Boolean {
        val value = obj[key] as? JsonPrimitive ?: return false
        if (value.content.equals("true", ignoreCase = true)) return true
        return value.content.toDoubleOrNull()?.let { it != 0.0 } ?: false
    }

    private val PRESSURE_KEYS = listOf(
        "p_low",
        "p_high",
        "v_supply",
        "ratio_low",
        "ratio_high",
        "fault_low",
        "fault_high",
        "fault_supply",
        "offset_low",
        "offset_high",
        "zeroed",
        "zero_at",
    )

    const val CMD_ZERO = "zero"
    const val ERR_PRESSURE = "pressure"
}
