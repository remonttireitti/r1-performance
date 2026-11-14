package fi.remonttireitti.r1.data

/**
 * Tallennusavainten nimet ja käyttäjän vaihdon sääntö.
 *
 * Sääntö on sama molemmissa versioissa (moderni ja legacy): käyttäjän
 * vaihdossa poistetaan **vain kirjautumistiedot**. Laitteen avain,
 * anturikanavien roolit ja Testo Smart -lähde säilyvät, joten uusi käyttäjä
 * pääsee heti mittaamaan eikä laitetta tarvitse rekisteröidä uudelleen.
 */
object SessionKeys {

    /** Kirjautumisen access token. */
    const val ACCESS_TOKEN = "access_token"

    /** Kirjautumisen refresh token. */
    const val REFRESH_TOKEN = "refresh_token"

    /** Kirjautuneen käyttäjän sähköposti. */
    const val EMAIL = "email"

    /** Laitteen avain bc-smartappissa. */
    const val DEVICE_KEY = "device_key"

    /** Rekisteröidyn laitteen tunnus. */
    const val DEVICE_ID = "device_id"

    /** Käyttäjä, jolle laite on rekisteröity. */
    const val REGISTERED_USER = "registered_user"

    /** Käsin annettu Testo Smart -osoite. */
    const val TESTO_HOST = "testo_host"

    /** Viimeisin löydetty Testo Smart -osoite. */
    const val LAST_TESTO_HOST = "last_testo_host"

    /** Etuliite anturiroolien tallennusavaimille. */
    const val ROLE_PREFIX = "role_"

    /** Etuliite kanavakohtaisten roolien tallennusavaimille. */
    const val CHANNEL_ROLE_PREFIX = "channel_role_"

    /** Etuliite kanavakohtaisten mittauspaikkojen tallennusavaimille. */
    const val CHANNEL_SLOT_PREFIX = "channel_slot_"

    /**
     * Avaimet, jotka poistetaan käyttäjän vaihdossa.
     */
    val AUTH_KEYS: List<String> = listOf(ACCESS_TOKEN, REFRESH_TOKEN, EMAIL)

    /**
     * Onko avain kirjautumiseen kuuluva.
     *
     * Vain nämä poistetaan käyttäjän vaihdossa. Laitteen avain, roolit ja
     * Testo-lähde eivät kuulu tähän joukkoon.
     */
    fun isAuthKey(key: String): Boolean = key in AUTH_KEYS

    /**
     * Avaimet, jotka poistetaan käyttäjän vaihdossa.
     *
     * Laitteen avain, rekisteröidyn käyttäjä, anturiroolit ja Testo-lähde
     * säilyvät, joten uusi käyttäjä pääsee heti mittaamaan.
     *
     * @param storedKeys tallennuksessa olevat avaimet
     * @return poistettavat avaimet
     */
    fun keysToRemove(storedKeys: Collection<String>): Set<String> =
        storedKeys.filter { isAuthKey(it) }.toSet()
}
