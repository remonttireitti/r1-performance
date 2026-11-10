package fi.remonttireitti.r1.ble

/**
 * Testo Smart -anturien BLE-protokolla.
 *
 * Testo ei tarjoa Testo Smart Appin ulkopuolista rajapintaa, mutta itse
 * Smart App lukee antureita avoimella BLE-protokollalla, jonka voimme toteuttaa
 * omassa sovelluksessamme:
 *
 *  - palvelu   FFF0
 *  - kirjoitus FFF1  (komento "käynnistä mittaus")
 *  - ilmoitus  FFF2  (mittausarvot)
 *
 * Mittausarvot tulevat ilmoitusviesteinä, joissa sanamerkki (ASCII) on
 * ennen arvoa. Arvo on 4 tavua IEEE-754 little-endian -liukuluku.
 *
 * Paine (549i): "DifferentialPressure" (Pa) ja "BatteryLevel" (%).
 * Lämpötila (115i): "Temperature" (°C) ja "BatteryLevel" (%).
 *
 * Lähde: Testo Smart Probes -BLE-protokolla (Serial-Studio Testo T549i -esimerkki).
 */
object TestoProtocol {

    val SERVICE_UUID = "0000fff0-0000-1000-8000-00805f9b34fb"
    val WRITE_UUID = "0000fff1-0000-1000-8000-00805f9b34fb"
    val NOTIFY_UUID = "0000fff2-0000-1000-8000-00805f9b34fb"

    /**
     * Anturin käynnistyksen lähetettävät komennot FFF1-ominaisuuteen.
     * Kolme peräkkäistä PDU:ta kytkevät mittauksen päälle.
     */
    val ENABLE_COMMANDS = listOf(
        "5600030000000C69023E81",
        "200000000000077B",
        "110000000000035A",
    )

    /** Sanamerkki -> mittausarvon nimi. */
    val MARKERS = mapOf(
        "DifferentialPressure" to "pressure_pa",
        "AbsolutePressure" to "absolute_pressure_pa",
        "Temperature" to "temperature_c",
        "BatteryLevel" to "battery_pct",
    )

    /** Sanamerkin pituus: arvo alkaa heti merkin jälkeen. */
    private val markerLengths = MARKERS.keys.map { it to it.toByteArray(Charsets.US_ASCII).size }

    /**
     * Etsii sanamerkin ilmoitusviestistä ja palauttaa merkin jälkeisen
     * IEEE-754 LE -liukuluvun.
     */
    fun parseValue(frame: ByteArray, marker: String): Float? {
        val offset = indexOfMarker(frame, marker) ?: return null
        if (offset + 4 > frame.size) return null
        return java.nio.ByteBuffer.wrap(frame, offset, 4)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .float
    }

    /** Palauttaa kaikki viestissä löytyvät sanamerkit ja niiden arvot. */
    fun parseAll(frame: ByteArray): Map<String, Float> {
        val result = mutableMapOf<String, Float>()
        for ((marker, key) in MARKERS) {
            val value = parseValue(frame, marker) ?: continue
            result[key] = value
        }
        return result
    }

    /** Palauttaa raakaisen ilmoitusviestin hex-muodossa (virheanalyysiin). */
    fun toHex(frame: ByteArray): String =
        frame.joinToString("") { "%02X".format(it) }

    private fun indexOfMarker(frame: ByteArray, marker: String): Int? {
        val needle = marker.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || needle.size > frame.size) return null
        outer@ for (i in 0..frame.size - needle.size) {
            for (j in needle.indices) {
                if (frame[i + j] != needle[j]) continue@outer
            }
            return i + needle.size
        }
        return null
    }

    /** Paine pascaleina -> baareina (gauge). */
    fun paToBar(pa: Float): Float = pa / 100_000f
}
