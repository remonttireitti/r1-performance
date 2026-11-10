package fi.remonttireitti.r1.data

/**
 * Istunnon uudistaminen, käyttäjän vaihto ja laitteen rekisteröinti.
 *
 * Supasen access token vanhenee tunnin kuluttua. Ilman uudistusta tabletti
 * vaatisi kirjautumista uudelleen joka tunti, vaikka käyttäjä ei ole tehnyt
 * mitään. Tämä luokka uusii istunnon refresh tokenilla ja tallentaa uudet
 * tunnukset takaisin tallennukseen.
 *
 * ## Tärkeää
 *
 * Istunto uudistetaan vain, kun se on aidosti vanhentunut. Pilvipalvelun
 * hetkellinen katkos ei saa kirjaa käyttäjää ulos - mittaus ja COP-laskenta
 * toimivat myös ilman pilveä, ja synkki jatkuu kun yhteys palaa.
 *
 * Laitteen rekisteröinti tehdään vain kerran kirjautumista kohti:
 * `r1_register_device`-RPC kiertää laitteen avaimen joka kerta, joten
 * liian tiheä rekisteröinti rikkoo muualla käytössä olevan avaimen.
 *
 * Luokka on jaettu molemmille versioille (moderni ja legacy).
 */

/**
 * Kirjautumisen ja laitteen rekisteröinnin tallennus.
 *
 * Toteutus on erillinen tallennuksesta: moderni versio käyttää DataStorea ja
 * legacyversio SharedPreferencesia.
 */
interface SessionStore {

    /** Nykyinen access token. */
    suspend fun accessToken(): String?

    /** Nykyinen refresh token. */
    suspend fun refreshToken(): String?

    /** Tallentaa uudet tunnukset. */
    suspend fun saveSessionTokens(accessToken: String, refreshToken: String)

    /** Käyttäjä, jolle laite on rekisteröity (null, jos ei rekisteröity). */
    suspend fun registeredUser(): String?

    /**
     * Tallentaa rekisteröinnin tuloksen: laitteen avain, tunnus ja käyttäjä,
     * jolle laite rekisteröitiin.
     */
    suspend fun saveDeviceRegistration(registration: DeviceRegistration, user: String?)
}

/**
 * Istunnon tila käynnistyksen jälkeen.
 */
sealed class SessionState {

    /** Tunnuksia ei ole - näytetään kirjautumisnäkymä. */
    object Anonymous : SessionState()

    /**
     * Istunto on voimassa.
     *
     * @param accessToken käyttökelpoinen access token
     * @param refreshed true, jos istunto uudistettiin juuri nyt
     */
    data class Active(val accessToken: String, val refreshed: Boolean) : SessionState()

    /**
     * Tunnukset on hylätty - käyttäjän pitää kirjautua uudelleen.
     *
     * @param message käyttäjälle näytettävä selkokielinen syy
     */
    data class Rejected(val message: String) : SessionState()

    /**
     * Pilvipalvelu ei ole tavoitettavissa.
     *
     * Kirjautumista ei poisteta: vain synkki jää tauolle.
     *
     * @param message käyttäjälle näytettävä selkokielinen syy
     */
    data class Unreachable(val message: String) : SessionState()
}

/**
 * Istunnon ja laitteen rekisteröinnin hallinta.
 *
 * @param store tunnusten ja rekisteröinnin tallennus
 * @param refreshSession uudistus (Supasen refresh-token -päätös)
 * @param registerDevice laitteen rekisteröinti bc-smartappiin
 */
class SessionManager(
    private val store: SessionStore,
    private val refreshSession: suspend (String) -> Result<SupabaseAuthResponse>,
    private val registerDevice: suspend (String, String?) -> Result<DeviceRegistration>,
) {

    /**
     * Varmistaa käynnistyksessä, että kirjautuminen on voimassa.
     *
     * Jos tallennetut tunnukset ovat olemassa, istunto uudistetaan ensin
     * refresh tokenilla. Uudistuksen onnistuessa tunnukset tallennetaan ja
     * käyttäjä näkee sovelluksen heti.
     *
     * @return istunnon tila
     */
    suspend fun restore(): SessionState {
        val refreshToken = store.refreshToken()
        if (refreshToken.isNullOrBlank()) return SessionState.Anonymous
        return refresh(refreshToken)
    }

    /**
     * Uusii istunnon ja tallentaa uudet tunnukset.
     *
     * @param refreshToken käytettävä refresh token (oletus: tallennettu)
     * @return istunnon tila
     */
    suspend fun refresh(refreshToken: String? = null): SessionState {
        val token = refreshToken ?: store.refreshToken()
        if (token.isNullOrBlank()) return SessionState.Anonymous

        val result = refreshSession(token)
        if (result.isSuccess) {
            val auth = result.getOrNull() ?: return SessionState.Anonymous
            store.saveSessionTokens(auth.accessToken, auth.refreshToken)
            return SessionState.Active(auth.accessToken, refreshed = true)
        }
        return classify(result.exceptionOrNull())
    }

    /**
     * Uusii istunnon ja palauttaa uuden access tokenin.
     *
     * Käytetään lähetysvirheen jälkeen: kerran yritystä riittää.
     *
     * @return uusi access token tai null, jos istuntoa ei voitu uudistaa
     */
    suspend fun refreshAccessToken(): String? {
        val state = refresh()
        return (state as? SessionState.Active)?.accessToken
    }

    /**
     * Varmistaa, että laite on rekisteröity käyttäjälle.
     *
     * Rekisteröinti tehdään vain, jos laite ei ole jo rekisteröity tälle
     * käyttäjälle: RPC kiertää laitteen avaimen, joten turha rekisteröinti
     * rikkoo muualla käytössä olevan avaimen.
     *
     * @param accessToken käyttäjän access token
     * @param companyId käyttäjän yritys (valinnainen - laite voi olla
     *   käyttäjäkohtainen)
     * @param user kirjautuneen käyttäjän tunniste (sähköposti)
     * @param force rekisteröidään vaikka laite olisi jo rekisteröity
     * @return rekisteröinnin tulos
     */
    suspend fun ensureDeviceRegistered(
        accessToken: String,
        companyId: String?,
        user: String?,
        force: Boolean = false,
    ): Result<DeviceRegistration> {
        if (!force && user != null && store.registeredUser() == user) {
            // Laite on jo rekisteröity tälle käyttäjälle: avainta ei
            // kierretä uudelleen.
            return Result.failure(AlreadyRegisteredException())
        }
        val result = registerDevice(accessToken, companyId)
        if (result.isSuccess) {
            store.saveDeviceRegistration(result.getOrThrow(), user)
        }
        return result
    }

    /**
     * Luokittelee virheen: hylätty tunnus vaatii kirjautumista, muu virhe
     * (esim. verkkohäiriö) vain hidastaa synkkiä.
     */
    private fun classify(error: Throwable?): SessionState {
        val code = (error as? SupabaseException)?.code
        return when {
            code != null && code in 400..499 -> SessionState.Rejected(REJECTED_MESSAGE)
            else -> SessionState.Unreachable(UNREACHABLE_MESSAGE)
        }
    }

    companion object {
        /** Viesti, kun tunnukset on hylätty. */
        const val REJECTED_MESSAGE = "Istunto on vanhentunut – kirjaudu uudelleen"

        /** Viesti, kun pilvipalvelu ei ole tavoitettavissa. */
        const val UNREACHABLE_MESSAGE =
            "bc-smartappiin ei saada yhteyttä – mittaus jatkuu, synkki alkaa myöhemmin"
    }
}

/**
 * Laite on jo rekisteröity tälle käyttäjälle.
 *
 * Ei ole virhe: tarkoituksella vältetään avaimen turhaa kiertämistä.
 */
class AlreadyRegisteredException : Exception("Laite on jo rekisteröity")
