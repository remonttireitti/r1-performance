package fi.remonttireitti.r1.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * ISO-8601-aikaleimat ilman `java.time`-riippuvuutta.
 *
 * `java.time` on käytettävissä vasta Android 8.0:sta (API 26), mutta
 * R1 Mittari -sovellus ajetaan myös Galaxy Tab 3:lla (Android 4.4).
 * Siksi aikaleimat muodostetaan `SimpleDateFormatilla`.
 */
object Timestamps {

    /** Nykyinen aika ISO-8601-muodossa (UTC, millisekunnin tarkkuudella). */
    fun nowIso(): String = iso(System.currentTimeMillis())

    /**
     * Muuntaa epoch-millisekunnit ISO-8601-muotoon.
     *
     * @param millis epoch-millisekunnit
     */
    fun iso(millis: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(millis))
    }
}
