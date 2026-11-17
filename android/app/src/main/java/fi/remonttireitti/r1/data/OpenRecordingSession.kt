package fi.remonttireitti.r1.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Käynnissä oleva tallennusjakso.
 *
 * Sähkökatkon jälkeen tämä on ainoa varma tieto siitä, jatkuuko
 * tallennus: jakso on palvelimella auki, vaikka laite käynnistyi
 * uudelleen.
 *
 * @param id jakson tunnus
 * @param startedAtMillis milloin jakso aloitettiin (epoch-ms)
 */
data class OpenRecordingSession(
    val id: String,
    val startedAtMillis: Long?,
    /** Jakson laite. Null, jos rivi ei kerro laitetta. */
    val deviceId: String? = null,
)

/**
 * Palvelimen vastaus avoimesta tallennusjaksosta.
 *
 * Vastaus on lista, jossa on käynnissä olevat jaksot:
 * `[{"id":"...","started_at":"2026-11-14T12:00:00.000Z"}]`.
 *
 * Parsinta on erotettu verkkohauusta, jotta sitä voi testata ilman
 * verkkoa.
 */
object OpenRecordingSessionParser {

    /**
     * Parsii ensimmäisen avoimen tallennusjakson.
     *
     * @param body palvelimen vastaus
     * @return jakso tai null, jos mitään ei ollut auki
     */
    fun parse(body: String): OpenRecordingSession? {
        val id = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.get(1)
        if (id.isNullOrBlank()) return null
        val startedAt = Regex("\"started_at\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.let { parseIso(it) }
        val deviceId = Regex("\"device_id\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        return OpenRecordingSession(id = id, startedAtMillis = startedAt, deviceId = deviceId)
    }

    /**
     * Muuntaa ISO-8601-aikaleiman epoch-millisekunteihin.
     *
     * Aikaleiman muoto on sama kuin `Timestamps.iso`, joten käytetään
     * samaa jäsentää.
     *
     * @param value ISO-8601-aikaleima
     * @return epoch-millisekunnit tai null, jos aikaleima on virheellinen
     */
    private fun parseIso(value: String): Long? = runCatching {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        format.parse(value)?.time
    }.getOrNull()
}

/**
 * Estää toisen tallennuksen, kun projektiin on jo auki jakso toiselta laitteelta.
 *
 * Sama laite jatkaa omaa jaksoaan. Jakso ilman laitetunnusta ei ole toisen
 * laitteen jakso, joten sitä jatketaan eikä uutta riviä avata.
 */
object RecordingSessionGuard {
    fun isForeign(sessionDeviceId: String?, localDeviceId: String?): Boolean {
        val session = sessionDeviceId?.trim().orEmpty()
        if (session.isEmpty()) return false
        return session != localDeviceId?.trim().orEmpty()
    }

    fun message(deviceLabel: String): String = "Tallennus käynnissä laitteella $deviceLabel"
}

/**
 * Laitteen näyttönimi `r1_devices`-rivistä.
 *
 * Nimi on ensisijainen. Jos nimeä ei ole, käytetään laitetunnusta.
 */
object DeviceLabelParser {
    fun parse(body: String): String? {
        val name = text(body, "name")
        if (!name.isNullOrBlank()) return name
        val hardware = text(body, "hardware_id")
        if (!hardware.isNullOrBlank()) return hardware
        return null
    }

    private fun text(body: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"")
            .find(body)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
}
