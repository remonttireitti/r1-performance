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
 * HUOM: "DifferentialPressure" on differentiaalipaine (hPa), ei absoluuttipaine.
 * Testo Smart -sovellus näyttää 549i-anturin paineen hPa-muodossa.
 */
object TestoLiveParser {

    /** Teston virallinen datamuoto. */
    private val json = Json { ignoreUnknownKeys = true }

    /** Anturin mitattu kanava. */
    data class ProbeChannel(
        val serial: String,
        val deviceId: String,
        val values: Map<String, String>,
    ) {
        /** Anturin tyyppi, esim. "T549i". */
        val model: String get() = deviceId

        /** Onko tämä paineanturi (549i, 510i, 405i...). */
        val isPressureProbe: Boolean
            get() = deviceId.contains("549") || deviceId.contains("510") ||
                deviceId.contains("405") || values.keys.any { it.contains("Pressure", ignoreCase = true) }

        /** Onko tämä lämpötilaanturi (115i, 605i, 805i...). */
        val isTemperatureProbe: Boolean
            get() = values.keys.any { it.contains("Temperature", ignoreCase = true) }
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
     * Lukee lämpötilan kanavasta.
     *
     * @return lämpötila celsiuksena, tai null jos arvoa ei ole / se on virheellinen
     */
    fun temperatureC(channel: ProbeChannel): Double? {
        val raw = channel.values.entries
            .firstOrNull { it.key.contains("Temperature", ignoreCase = true) }
            ?.value ?: return null
        return parseNumeric(raw)?.let { (_, value, unit) ->
            when (unit.lowercase()) {
                "°c", "c" -> value
                "°f", "f" -> (value - 32.0) * 5.0 / 9.0
                "k" -> value - 273.15
                else -> value
            }
        }
    }

    /**
     * Lukee paineen kanavasta ja muuntaa baareiksi (gauge).
     *
     * HUOM: Testo Smart näyttää paineen differentiaalipaineena (hPa).
     * Differentiaalipaine on paine-eron suuruus, ei absoluuttipaine, joten
     * sitä ei voi suoraan käyttää kylmäaineen paineena. Tämä funktio
     * palauttaa siitä huolimatta baarit, mutta [PressureKind] kertoo
     * lukijan tyypin, jotta käyttäjä osaa valita oikean.
     *
     * @return paine baareina (gauge)
     */
    fun pressureBarG(channel: ProbeChannel): Double? {
        val raw = channel.values.entries
            .firstOrNull { it.key.contains("Pressure", ignoreCase = true) }
            ?.value ?: return null
        return parseNumeric(raw)?.let { (_, value, unit) ->
            when (unit.lowercase()) {
                "bar" -> value
                // 1 bar = 1000 hPa
                "hpa" -> value / 1000.0
                // 1 bar = 100 kPa
                "kpa" -> value / 100.0
                // 1 bar = 1000 mbar
                "mbar" -> value / 1000.0
                // 1 bar = 100 000 Pa
                "pa" -> value / 100_000.0
                else -> value
            }
        }
    }

    /**
     * Onko painelukema absoluuttipaine vai differentiaalipaine.
     *
     * Testo Smart näyttää paineantureiden arvon differentiaalipaineena
     * (hPa). Kylmäaineen absoluuttipaineen laskemiseksi tarvitaan
     * paine-ero, joten käyttäjän on huomioitava tämä mittauksen
     * asennuksessa.
     */
    enum class PressureKind {
        /** Differentiaalipaine (hPa) - paine-ero, ei absoluuttipaine. */
        Differential,

        /** Absoluuttipaine. */
        Absolute,
    }

    /** Painelukeman tyyppi. */
    fun pressureKind(channel: ProbeChannel): PressureKind {
        val raw = channel.values.entries
            .firstOrNull { it.key.contains("Pressure", ignoreCase = true) }
            ?.value ?: return PressureKind.Differential
        val unit = parseNumeric(raw)?.third?.lowercase() ?: return PressureKind.Differential
        return if (unit == "bar" || unit == "mbar") PressureKind.Absolute else PressureKind.Differential
    }

    /**
     * Lukee akun tason kanavasta (%).
     */
    fun batteryPct(channel: ProbeChannel): Double? {
        val raw = channel.values.entries
            .firstOrNull { it.key.contains("Battery", ignoreCase = true) }
            ?.value ?: return null
        return parseNumeric(raw)?.second
    }

    /**
     * Jäsentää merkkijonoarvon muotoon "21.4°C" tai "21,4°C".
     *
     * @return arvo, määrä ja yksikkö; null jos arvo ei ole luku (esim. "---",
     *         "+++", "xxx" tai "-")
     */
    fun parseNumeric(raw: String): Triple<Double, Double, String>? {
        val trimmed = raw.trim()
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
}
