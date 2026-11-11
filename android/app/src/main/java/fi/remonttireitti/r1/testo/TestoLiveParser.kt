package fi.remonttireitti.r1.testo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Testo Smart -sovelluksen live-arvojen jäsentäjä.
 *
 * Teston HTTP-rajapinta palauttaa arvot **merkkijonoina**, joissa arvo ja
 * yksikkö on yhdistetty ilman väliä. Lisäksi desimaalierotin noudattaa
 * Testo Smart -sovelluksen kieltä (suomeksi "21,4°C", englanniksi "21.4°C").
 *
 * Tyypillinen vastaus (`GET /api/data/live`):
 * ```json
 * {
 *   "40123456": {"DeviceId":"T115i","Serial":"40123456","Temperature":"21.4°C"},
 *   "51234567": {"DeviceId":"T549i","Serial":"51234567","DifferentialPressure":"12.35hPa"},
 *   "AppVersion":"33.1.0"
 * }
 * ```
 *
 * ## Kaikki anturit, kaikki kanavat
 *
 * Jokainen Testo Smart -sovelluksen mittauskanava tulkitaan omaksi
 * [MeasuredChannel]-tyypeiksi: lämpötila, paine (myös alipaine ja
 * differentiaalipaine), ilman nopeus, tilavirtaus, kosteus, kastepiste,
 * teho, energia, virta ja jännite. **Anturimallia ei rajata**: 549i,
 * 510i, 405i, 115i, 605i tai mikä tahansa uusi malli toimii samalla tavalla.
 *
 * HUOM: kanavan nimi riippuu anturista. 549i (kylmäpiirin paine) ilmoittaa
 * kanavan `PressureT549i` yksiköllä **bar** - se on suhteellinen paine
 * ilmanpaineeseen nähden (mittausalue −1…+60 bar). 510i (ilmavirtaus)
 * ilmoittaa kanavan `DifferentialPressure` yksiköllä hPa, joka on paine-ero.
 *
 * HUOM: suomalaisessa kielessä Testo käyttää pilkkua desimaalierottimena ja
 * **Unicode-miinusta** (U+2212) negatiivisissa arvoissa: "−0,13bar".
 */
object TestoLiveParser {

    /** Teston virallinen datamuoto. */
    private val json = Json { ignoreUnknownKeys = true }

    /** Ilmanpaine (bar) - gauge-paineen muuntamiseksi absoluuttiseksi. */
    const val ATMOSPHERE_BAR = 1.01325

    /** Anturin mitattu kanava. */
    data class ProbeChannel(
        val serial: String,
        val deviceId: String,
        val values: Map<String, String>,
    ) {
        /** Anturin tyyppi, esim. "T549i". */
        val model: String get() = deviceId

        /**
         * Anturin kaikki mittauskanavat SI-yksiköissä.
         *
         * Kanavat ovat kukin erillinen mittaus: esimerkiksi 510i antaa
         * differentiaalipaineen ja tilavirtauden, joten ne voidaan roolittaa
         * toisistaan riippumatta.
         */
        val channels: List<MeasuredChannel> by lazy {
            values.entries.map { (name, raw) -> measure(name, raw) }
        }

        /** Onko tämä paineanturi (549i, 510i, 405i...). */
        val isPressureProbe: Boolean
            get() = channels.any { it.kind == ChannelKind.Pressure }

        /** Onko tämä lämpötilaanturi (115i, 605i, 805i...). */
        val isTemperatureProbe: Boolean
            get() = channels.any { it.kind == ChannelKind.Temperature }

        /** Onko tämä ilmanvirtaus- tai nopeusanturi (pihtimittari). */
        val isFlowProbe: Boolean
            get() = channels.any {
                it.kind == ChannelKind.Velocity || it.kind == ChannelKind.VolumeFlow
            }

        /** Onko tämä kosteusanturi. */
        val isHumidityProbe: Boolean
            get() = channels.any { it.kind == ChannelKind.Humidity }

        /** Etsii kanavaa nimen perusteella. */
        fun channel(name: String): MeasuredChannel? =
            channels.firstOrNull { it.name.equals(name, ignoreCase = true) }

        /** Ensimmäinen kanava annetussa tyypissä. */
        fun firstOf(kind: ChannelKind): MeasuredChannel? =
            channels.firstOrNull { it.kind == kind }
    }

    /** Jäsentetty live-datasta. */
    data class LiveData(
        val probes: List<ProbeChannel>,
        val appVersion: String?,
    ) {
        /** Etsii anturin sarjanumeron perusteella. */
        fun bySerial(serial: String): ProbeChannel? = probes.firstOrNull { it.serial == serial }

        /** Kaikki paineanturit. */
        val pressureProbes: List<ProbeChannel> get() = probes.filter { it.isPressureProbe }

        /** Kaikki lämpötilaanturit. */
        val temperatureProbes: List<ProbeChannel> get() = probes.filter { it.isTemperatureProbe }

        /** Kaikki kanavat yhtenä listana (anturin tunnuksineen). */
        val allChannels: List<ChannelRef>
            get() = probes.flatMap { probe ->
                probe.channels.map { ChannelRef(probe.serial, probe.model, it) }
            }
    }

    /**
     * Yksi mittauskanava yhdistettynä anturiin.
     *
     * @param serial anturin sarjanumero
     * @param model anturin malli (esim. "T405i")
     * @param channel kanavan mittausarvo
     */
    data class ChannelRef(
        val serial: String,
        val model: String,
        val channel: MeasuredChannel,
    ) {
        /** Avain, jolla rooli tallennetaan. */
        val key: String get() = TestoChannelKeys.key(serial, channel.name)

        /** Kuvaus käyttöliittymää varten. */
        val title: String get() = "$model · ${channel.name}"
    }

    /**
     * Jäsentää Teston live-datan JSON-tekstistä.
     *
     * @param body vastausteksti (`GET /api/data/live`)
     * @return jennetty data; tyhjä lista, jos JSON ei ole kelvollinen
     */
    fun parse(body: String): LiveData {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return LiveData(emptyList(), null)

        val probes = mutableListOf<ProbeChannel>()
        var appVersion: String? = null

        for ((key, element) in root) {
            // Sovelluksen versio on erillinen avain, ei anturi.
            if (key == "AppVersion") {
                appVersion = (element as? JsonPrimitive)?.content
                continue
            }

            val obj = element as? JsonObject ?: continue
            val deviceId = (obj["DeviceId"] as? JsonPrimitive)?.content ?: continue
            val serial = (obj["Serial"] as? JsonPrimitive)?.content ?: key

            // Kerätään vain mittauskanavat (ei Serial/ DeviceId).
            val values = obj.entries
                .filter { (name, value) ->
                    name != "Serial" && name != "DeviceId" && value is JsonPrimitive
                }
                .associate { (name, value) -> name to (value as JsonPrimitive).content }

            if (values.isEmpty()) continue
            probes += ProbeChannel(serial = serial, deviceId = deviceId, values = values)
        }

        return LiveData(probes, appVersion)
    }

    /**
     * Tulkitsee yhden kanavan arvon ja yksikön SI-muotoon.
     *
     * @param name kanavan nimi (esim. "Velocity")
     * @param raw arvomerkinnät (esim. "0,03m/s")
     */
    fun measure(name: String, raw: String): MeasuredChannel {
        val kind = kindOf(name)
        val parsed = parseNumeric(raw)
        if (parsed == null) {
            return MeasuredChannel(name = name, raw = raw, kind = kind, value = null, unit = "")
        }
        val (value, _, unit) = parsed
        return when (kind) {
            ChannelKind.Temperature ->
                MeasuredChannel(name, raw, kind, TestoUnits.temperatureToC(value, unit), "°C")
            ChannelKind.Pressure ->
                MeasuredChannel(name, raw, kind, TestoUnits.pressureToBar(value, unit), "bar")
            ChannelKind.Velocity ->
                MeasuredChannel(name, raw, kind, TestoUnits.velocityToMs(value, unit), "m/s")
            ChannelKind.VolumeFlow ->
                MeasuredChannel(name, raw, kind, TestoUnits.volumeFlowToM3h(value, unit), "m³/h")
            ChannelKind.Humidity ->
                MeasuredChannel(name, raw, kind, value, "%")
            ChannelKind.DewPoint ->
                MeasuredChannel(name, raw, kind, TestoUnits.temperatureToC(value, unit), "°C")
            ChannelKind.Power ->
                MeasuredChannel(name, raw, kind, TestoUnits.powerToW(value, unit), "W")
            ChannelKind.Energy ->
                MeasuredChannel(name, raw, kind, TestoUnits.energyToWh(value, unit), "Wh")
            ChannelKind.Current ->
                MeasuredChannel(name, raw, kind, TestoUnits.currentToA(value, unit), "A")
            ChannelKind.DirectCurrent ->
                MeasuredChannel(name, raw, kind, TestoUnits.currentToA(value, unit), "A")
            ChannelKind.PowerFactor ->
                MeasuredChannel(name, raw, kind, value, "")
            ChannelKind.Voltage ->
                MeasuredChannel(name, raw, kind, TestoUnits.voltageToV(value, unit), "V")
            ChannelKind.Unknown -> MeasuredChannel(name, raw, kind, value, unit)
        }
    }

    /** Päättelee kanavan tyypin nimestä. */
    fun kindOf(name: String): ChannelKind = when {
        name.contains("Temperature", ignoreCase = true) -> ChannelKind.Temperature
        name.contains("Pressure", ignoreCase = true) -> ChannelKind.Pressure
        name.contains("Velocity", ignoreCase = true) ||
            name.contains("Speed", ignoreCase = true) -> ChannelKind.Velocity
        name.contains("VolumeFlow", ignoreCase = true) ||
            name.contains("Flow", ignoreCase = true) -> ChannelKind.VolumeFlow
        name.contains("DewPoint", ignoreCase = true) -> ChannelKind.DewPoint
        name.contains("Humidity", ignoreCase = true) -> ChannelKind.Humidity
        name.contains("Energy", ignoreCase = true) -> ChannelKind.Energy
        // Tehokerroin ennen tehoa: "PowerFactor" sisältää sanan "Power".
        name.contains("PowerFactor", ignoreCase = true) -> ChannelKind.PowerFactor
        name.contains("Power", ignoreCase = true) -> ChannelKind.Power
        // Tasavirtapihtimittari ennen vaihtovirtapihtimittaria: "ClampCurrentDC".
        name.contains("CurrentDC", ignoreCase = true) ||
            name.contains("DCClamp", ignoreCase = true) -> ChannelKind.DirectCurrent
        name.contains("Current", ignoreCase = true) -> ChannelKind.Current
        name.contains("Voltage", ignoreCase = true) -> ChannelKind.Voltage
        else -> ChannelKind.Unknown
    }

    /**
     * Lukee lämpötilan kanavasta.
     *
     * @return lämpötila celsiuksena, tai null jos arvoa ei ole / se on virheellinen
     */
    fun temperatureC(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.Temperature)?.value

    /**
     * Lukee paineen kanavasta ja muuntaa baareiksi (gauge).
     *
     * @return paine baareina (gauge)
     */
    fun pressureBarG(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.Pressure)?.value

    /**
     * Lukee ilman nopeuden (pihtimittari) kanavasta.
     */
    fun velocityMs(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.Velocity)?.value

    /**
     * Lukee tilavirtauden kanavasta (m³/h).
     */
    fun volumeFlowM3h(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.VolumeFlow)?.value

    /**
     * Lukee suhteellisen kosteuden (%).
     */
    fun humidityPct(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.Humidity)?.value

    /**
     * Lukee kastepisteen (°C).
     */
    fun dewPointC(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.DewPoint)?.value

    /**
     * Lukee tehokanavan (W).
     */
    fun powerW(channel: ProbeChannel): Double? =
        channel.firstOf(ChannelKind.Power)?.value

    /**
     * Onko painelukema absoluuttipaine, suhteellinen paine vai differentiaalipaine.
     *
     * Testo Smart näyttää kukin anturi omalla kanavallaan:
     *
     *  - **549i** (korkea/matalapaine) → `PressureT549i`, yksikkö **bar**.
     *    Anturin mittausalue on −1…+60 bar, joten luku on **suhteellinen
     *    paine ilmanpaineeseen nähden** (bar g) – juuri se mitä kylmäpiirin
     *    laskenta tarvitsee. Negatiivinen arvo on mahdollinen (tyhjiö).
     *  - **510i / 405i** (ilmavirtaus) → `DifferentialPressure`, yksikkö **hPa**.
     *    Tämä on paine-ero, ei absoluuttipaine.
     *  - `AbsolutePressure` → absoluuttipaine.
     */
    enum class PressureKind {
        /** Differentiaalipaine (hPa) - paine-ero, ei absoluuttipaine. */
        Differential,

        /** Suhteellinen paine (bar g) - ilmanpaineeseen nähden. */
        Gauge,

        /** Absoluuttipaine (bar abs). */
        Absolute,
    }

    /** Painelukeman tyyppi. */
    fun pressureKind(channel: ProbeChannel): PressureKind {
        val entry = channel.firstOf(ChannelKind.Pressure) ?: return PressureKind.Differential
        return pressureKind(entry)
    }

    /** Painelukeman tyyppi yhdelle kanavalle. */
    fun pressureKind(channel: MeasuredChannel): PressureKind {
        val unit = TestoUnits.normalizeUnit(channel.unit)
        return when {
            channel.name.contains("Diff", ignoreCase = true) -> PressureKind.Differential
            channel.name.contains("Absolute", ignoreCase = true) -> PressureKind.Absolute
            // 549i ja muut bar-mittarit: suhteellinen paine ilmanpaineeseen.
            unit == "bar" || unit == "mbar" || unit == "psi" -> PressureKind.Gauge
            else -> PressureKind.Differential
        }
    }

    /**
     * Muuntaa painelukeman absoluuttiseksi paineeksi.
     *
     * @param value paine kanavan yksikössä (bar)
     * @param kind painon tyyppi
     * @return absoluuttipaine (bar)
     */
    fun absoluteBar(value: Double, kind: PressureKind): Double = when (kind) {
        PressureKind.Absolute -> value
        PressureKind.Gauge -> value + ATMOSPHERE_BAR
        // Differentiaalipaine on mitattu ilmanpaineeseen nähden, joten se
        // voidaan käsitellä gauge-paineena.
        PressureKind.Differential -> value + ATMOSPHERE_BAR
    }

    /**
     * Lukee akun tason kanavasta (%).
     */
    fun batteryPct(channel: ProbeChannel): Double? =
        channel.channels.firstOrNull { it.isBattery }?.value

    /**
     * Jäsentää merkkijonoarvon muotoon "21.4°C" tai "21,4°C".
     *
     * HUOM: Testo Smart käyttää suomalaisessa kielessä **Unicode-miinusta**
     * (U+2212) eikä ASCII-hypheniä, joten "−0,13bar" on normaali arvo.
     * Kaikki miinus- ja viivatyypit normalisoidaan ennen lukemista.
     *
     * @return arvo, määrä ja yksikkö; null jos arvo ei ole luku (esim. "---",
     *         "+++", "xxx" tai "-")
     */
    fun parseNumeric(raw: String): Triple<Double, Double, String>? {
        val trimmed = normalize(raw)
        if (trimmed.isEmpty()) return null

        // Etsi numero-osan loppu: ensimmäinen merkki, joka ei ole numero
        // tai desimaalierotin.
        var index = 0
        var seenSeparator = false
        while (index < trimmed.length) {
            val ch = trimmed[index]
            when {
                ch.isDigit() -> index++
                (ch == '.' || ch == ',') && !seenSeparator -> {
                    seenSeparator = true
                    index++
                }
                (ch == '-' || ch == '+') && index == 0 -> index++
                else -> break
            }
        }

        val numberPart = trimmed.substring(0, index).trim()
        val unit = trimmed.substring(index).trim()

        if (numberPart.isEmpty()) return null

        // Desimaalierotin: molemmat ovat mahdollisia. "21.4" ja "21,4".
        // Molemmissa pilkkua on käytettävä, jos molemmat esiintyvät -
        // tässä kuitenkin vain toinen on oikea.
        val normalized = when {
            numberPart.contains(',') && numberPart.contains('.') ->
                // "1.234,56" (saksa) tai "1,234.56" (englanti) - molemmat
                // ovat mahdollisia. Viimeisin erotin on desimaali.
                if (numberPart.lastIndexOf(',') > numberPart.lastIndexOf('.')) {
                    numberPart.replace(".", "").replace(',', '.')
                } else {
                    numberPart.replace(",", "")
                }
            numberPart.contains(',') -> numberPart.replace(',', '.')
            else -> numberPart
        }

        val value = normalized.toDoubleOrNull() ?: return null
        return Triple(value, value, unit)
    }

    /**
     * Normalisoi Teston arvomerkinnän.
     *
     * Testo Smart kirjoittaa suomalaisessa kielessä miinuksena **U+2212**
     * (matemaattinen miinusmerkki), ei ASCII-hypheninä. Lisäksi mittari
     * voi käyttää ei-breakattavaa välilyöntiä yksikön edessä.
     */
    private fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    '\u2212', '\u2013', '\u2014', '\uFF0D' -> '-'  // miinusmerkit
                    '\u00A0', '\u202F' -> ' '                   // ei-breakattavat välit
                    else -> ch
                },
            )
        }
        return sb.toString().trim()
    }
}
