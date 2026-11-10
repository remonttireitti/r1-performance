package fi.remonttireitti.r1.testo

/**
 * Testo Smart -yhteyden tila.
 *
 * ## Miksi tarvitaan
 *
 * Testo Smart -sovelluksesta luetaan arvoja HTTP:llä ja broadcastilla.
 * Yksittäinen lukuvirhe (aikakatkais, hetkellinen verkkovika) ei tarkoita,
 * että yhteys on poikki - silti anturit voivat näkyä listassa. Aiemmin tila
 * vaihtui heti "ei yhdistetty"-tilaan, vaikka viimeisin data oli tuoretta.
 *
 * ## Miten toimii
 *
 *  - jokainen onnistunut dataluku kirjaa `markDataReceived()`
 *  - yhteys on voimassa, kunnes data on yli [DATA_TIMEOUT_MS] vanhaa
 *  - yksittäinen virhe ei katkaise yhteyttä: vasta toistunut virhe tai
 *    varmasti puuttuva palvelin katkaisee sen
 *
 * Tila ei poista antureita listasta: käyttäjä näkee viimeisimmät kanavat ja
 * arvot myös silloin, kun yhteys on katkennut.
 */
class TestoConnectionState(
    /** Ajanlähde (testit voivat antaa oman kellon). */
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    @Volatile
    private var lastDataAtMillis: Long? = null

    /** Onko yhteys varmasti katkennut. */
    @Volatile
    private var disconnected = false

    /** Peräkkäisten lukuvirheiden määrä. */
    @Volatile
    private var failures = 0

    /**
     * Kirjaa onnistuneen datalukeman.
     *
     * @param nowMillis lukeman ajankohta
     */
    fun markDataReceived(nowMillis: Long = clock()) {
        lastDataAtMillis = nowMillis
        disconnected = false
        failures = 0
    }

    /**
     * Kirjaa yhteyden varmaisen katkeamisen (esim. palvelinta ei löydy).
     *
     * Tuore data pidetään silti näkyvissä: käyttäjä näkee viimeisimmät
     * arvot ja tiedon siitä, milloin ne saapuivat.
     *
     * @param nowMillis katkeamisen ajankohta
     */
    fun markDisconnected(nowMillis: Long = clock()) {
        disconnected = true
    }

    /**
     * Kirjaa lukuvirheen.
     *
     * Yksittäinen virhe ei katkaise yhteyttä. Yhteys katkeaa vasta, kun
     * virhe toistuu ja se on varmisti loppumassa (palvelinta ei löydy).
     *
     * @param nowMillis virheen ajankohta
     * @param definitive onko virhe sellainen, että palvelin on varmasti poikki
     */
    fun markFailure(nowMillis: Long = clock(), definitive: Boolean = false) {
        failures += 1
        if (!definitive) return
        if (failures < FAILURES_BEFORE_DISCONNECT) return
        // Tuore data on vahvempi signaali kuin virhe: vasta vanhentuneen
        // datan kohdalla yhteys katsotaan katkenneeksi.
        if (isFresh(nowMillis)) return
        markDisconnected(nowMillis)
    }

    /**
     * Kuinka monta sekuntia sitten data saapui.
     *
     * @return kulunut aika sekunteina, tai null jos dataa ei ole koskaan
     *         saatu
     */
    fun secondsSinceData(nowMillis: Long = clock()): Long? {
        val last = lastDataAtMillis ?: return null
        return ((nowMillis - last) / 1000L).coerceAtLeast(0L)
    }

    /**
     * Onko yhteys voimassa.
     *
     * Yhteys on voimassa, kun viimeisin data on korkeintään
     * [DATA_TIMEOUT_MS] vanhaa.
     */
    fun isConnected(nowMillis: Long = clock()): Boolean {
        if (disconnected) return false
        return isFresh(nowMillis)
    }

    /**
     * Yhteyden tila käyttöliittymää varten.
     *
     * @param nowMillis tarkastushetki
     */
    fun status(nowMillis: Long = clock()): TestoConnectionStatus {
        val seconds = secondsSinceData(nowMillis)
        val connected = isConnected(nowMillis)
        val text = when {
            !connected && seconds == null -> "Ei yhteyttä"
            !connected -> "Ei yhteyttä · viimeisin data $seconds s sitten"
            (seconds ?: 0L) <= 0L -> "Yhdetetty"
            else -> "Yhdetetty · data $seconds s sitten"
        }
        return TestoConnectionStatus(
            connected = connected,
            secondsSinceData = seconds,
            text = text,
        )
    }

    /** Onko data vielä tuoretta. */
    private fun isFresh(nowMillis: Long): Boolean {
        val last = lastDataAtMillis ?: return false
        return nowMillis - last <= DATA_TIMEOUT_MS
    }

    companion object {
        /** Yhteys katkeaa, kun dataa ei ole saatu 15 sekuntiin. */
        const val DATA_TIMEOUT_MS = 15_000L

        /** Montako peräkkäistä varmista virhettä katkaisee yhteyden. */
        const val FAILURES_BEFORE_DISCONNECT = 2

        /**
         * Onko virhe sellainen, että yhteys on varmasti poikki.
         *
         * Esimerkiksi "Testo Smart -sovellusta ei löydy" tarkoittaa, että
         * palvelin ei ole olemassa, kun ta yksittäinen aikakatkais ei.
         */
        fun isDefinitiveFailure(message: String?): Boolean {
            val text = message?.lowercase() ?: return false
            return text.contains("ei löydy") || text.contains("ei saada yhteyttä")
        }
    }
}

/**
 * Yhteyden tilan kuvaus.
 *
 * @param connected onko yhteys voimassa
 * @param secondsSinceData sekuntia viimeisimmästä datasta, null jos ei dataa
 * @param text käyttöliittymään näytettävä teksti
 */
data class TestoConnectionStatus(
    val connected: Boolean,
    val secondsSinceData: Long?,
    val text: String,
)
