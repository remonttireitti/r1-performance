package fi.remonttireitti.r1.testo

/**
 * Kanavakohtaisen roolin tallennusavain.
 *
 * Rooli tallennetaan anturin sarjanumeron ja kanavan nimen yhdistelmänä,
 * jotta **kaikki** Teston anturit ja kanavat voidaan käyttää rajoituksetta:
 * esimerkiksi 510i:n differentiaalipaine ja tilavirtaus eri rooleihin.
 */
object TestoChannelKeys {

    /** Muodostaa tallennusavaimen. */
    fun key(serial: String, channelName: String): String = "$serial#$channelName"

    /** Palauttaa avaimesta anturin sarjanumeron. */
    fun serialOf(key: String): String = key.substringBefore('#')

    /** Palauttaa avaimesta kanavan nimen. */
    fun channelOf(key: String): String = key.substringAfter('#', "")
}
