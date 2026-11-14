package fi.remonttireitti.r1.service

/**
 * Etukäteispalvelun tila.
 *
 * Tila päivittyy mittauksen ViewModelista, ja palvelu näyttää sen
 * jatkuvassa ilmoituksessa. Näin käyttäjä näee kohteessa ilman
 * ylläpitäjää, onko laite yhdessä pilven kanssa ja onko lukuja jonossa.
 *
 * @param measuring onko mittaus käynnissä
 * @param cloudConnected onko yhteys pilveen toimii
 * @param pendingReadings lähetettävissä olevien näytteiden määrä
 */
data class KeepAliveStatus(
    val measuring: Boolean = false,
    val cloudConnected: Boolean = false,
    val pendingReadings: Int = 0,
)

/**
 * Ilmoituksen teksti.
 *
 * Pelkkä tekstilaskenta, jotta se voidaan testata ilman Androidia.
 */
object KeepAliveStatusText {

    /** Ilmoituksen otsikko. */
    const val TITLE = "R1 Mittari mittaa"

    /**
     * Ilmoituksen tilarivi.
     *
     * @param status palvelun tila
     * @return tilarivi käyttäjälle
     */
    fun status(status: KeepAliveStatus): String {
        val parts = mutableListOf<String>()
        parts += if (status.cloudConnected) "Yhteys pilveen OK" else "Odottaa pilveä"
        if (status.pendingReadings > 0) {
            parts += "Jonossa ${status.pendingReadings} näytettä"
        }
        return parts.joinToString(" · ")
    }
}

/**
 * Vartija, joka varmistaa, että mittaus on käynnissä.
 *
 * Mittauksen logiikka asuu Activityn ViewModelissa, joten päänäkymän
 * kaatuminen pysäyttäisi mittauksen. Palvelu elää pidempään, joten se
 * käynnistää päänäkymän uudelleen, jos mittauksen merkki ei ole tullut
 * hetkeen. Näin laite palautuu itsestään myös käyttäjän tai järjestelmän
 * suljettua sovelluksen.
 *
 * Päätös on pelkkä funktio, jotta se voidaan testata ilman Androidia.
 */
object KeepAliveWatchdog {

    /**
     * Onko päänäkymä käynnistettävä uudelleen.
     *
     * @param status palvelun viimeisin tila
     * @param lastHeartbeatAt milloin mittaus viimeksi ilmoitti itsestään
     * @param now nykyinen aika millisekunteina
     * @param timeoutMs kuinka kauan merkki saa olla vanha
     * @return true, kun päänäkymä pitää käynnistää uudelleen
     */
    fun needsRestart(
        status: KeepAliveStatus,
        lastHeartbeatAt: Long,
        now: Long,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): Boolean {
        // Mittaus ei ole käynnissä: mitään ei tarvitse käynnistää.
        if (!status.measuring) return false
        // Merkkiä ei ole koskaan saatu: päänäkymä ei ole käynnistynyt.
        if (lastHeartbeatAt <= 0L) return true
        return now - lastHeartbeatAt > timeoutMs
    }

    /** Merkin vanhenemisaika millisekunteina. */
    const val DEFAULT_TIMEOUT_MS = 180_000L

    /** Vartijan tarkistusväli millisekunteina. */
    const val CHECK_INTERVAL_MS = 60_000L
}
