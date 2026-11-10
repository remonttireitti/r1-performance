package fi.remonttireitti.r1.testo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Testo Smart -sovelluksen discovery-viesti (UDP-broadcast portti 53955).
 *
 * Testo Smart lähettää verkkoon kerran sekunnissa broadcastin, joka
 * kertoo **sovelluksen** IP-osoitteen verkkossa:
 *
 * ```json
 * {"AppVersion":"33.1.0","DeviceId":"SmartProbesApp","FirmwareVersion":"",
 *  "HttpServerIPv4":"192.168.178.34","HttpServerPort":53956,"Serial":"1804289383"}
 * ```
 *
 * Tämä on se kanava, jolla tabletti löytää **iPhone 16:n**, jossa
 * Testo Smart pyörii. Viestin lähettäjän IP-osoitetta ei tarvita, koska
 * `HttpServerIPv4` kertoo sen suoraan.
 *
 * HUOM: `HttpServerPort` **ei** ole HTTP-portti - HTTP on aina portissa
 * 54000 (ks. [TestoHttpClient.HTTP_PORT]).
 */
data class TestoDiscoveryInfo(
    /** Testo Smart -sovelluksen IP-osoite lähiverkossa. */
    val host: String,
    /** Testo Smart -sovelluksen versio. */
    val appVersion: String?,
    /** Testo Smart -asennuksen satunnainen tunnus (ei laitevalmisten sarjanumero). */
    val serial: String?,
    /** Aina "SmartProbesApp" testo Smartille. */
    val deviceId: String?,
)

/** Jäsentää Testo Smart -sovelluksen discovery-viestit. */
object TestoDiscovery {

    /** Teston virallinen datamuoto. */
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Jäsentää discovery-viestin.
     *
     * @param raw UDP-datagramin sisältö
     * @return tiedot, tai null jos viesti ei ole kelvollinen discovery-viesti
     */
    fun parse(raw: String): TestoDiscoveryInfo? {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return null

        val host = (root["HttpServerIPv4"] as? JsonPrimitive)?.content?.trim().orEmpty()
        if (host.isEmpty()) return null

        return TestoDiscoveryInfo(
            host = host,
            appVersion = (root["AppVersion"] as? JsonPrimitive)?.content,
            serial = (root["Serial"] as? JsonPrimitive)?.content,
            deviceId = (root["DeviceId"] as? JsonPrimitive)?.content,
        )
    }

    /**
     * Onko IP-osoite kelvollinen IPv4-osoite.
     *
     * Käytetään ennen HTTP-pyyntöä, jotta väärin kirjoitettu osoite ei
     * aiheuta pitkää yhteydenottoa.
     */
    fun isValidIpv4(value: String): Boolean {
        val parts = value.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 &&
                part.all { it.isDigit() } &&
                (part.toIntOrNull() ?: -1) in 0..255
        }
    }
}
