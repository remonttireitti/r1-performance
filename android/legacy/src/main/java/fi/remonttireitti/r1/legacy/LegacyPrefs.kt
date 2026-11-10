package fi.remonttireitti.r1.legacy

import android.content.Context
import android.content.SharedPreferences
import fi.remonttireitti.r1.data.DeviceRegistration
import fi.remonttireitti.r1.data.SessionKeys
import fi.remonttireitti.r1.data.SessionStore

/**
 * Legacy-version tallennus (SharedPreferences).
 *
 * Moderni versio käyttää AndroidX DataStorea, joka vaatii uudemman Androidin.
 * Galaxy Tab 3 (Android 4.4) käyttää tätä.
 */
class LegacyPrefs(context: Context) : SessionStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("r1_legacy", Context.MODE_PRIVATE)

    /** Kirjautumisen access token. */
    var accessToken: String?
        get() = prefs.getString(KEY_ACCESS_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()

    /** Kirjautumisen refresh token. */
    var refreshToken: String?
        get() = prefs.getString(KEY_REFRESH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_REFRESH_TOKEN, value).apply()

    /** Kirjautuneen käyttäjän sähköposti. */
    var email: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    /** Laitteen `device_key` bc-smartappissa. */
    var deviceKey: String?
        get() = prefs.getString(KEY_DEVICE_KEY, null)
        set(value) = prefs.edit().putString(KEY_DEVICE_KEY, value).apply()

    /** Rekisteröidyn laitteen id. */
    var deviceId: String?
        get() = prefs.getString(KEY_DEVICE_ID, null)
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    /** Käyttäjä, jolle laite on rekisteröity. */
    var registeredUser: String?
        get() = prefs.getString(KEY_REGISTERED_USER, null)
        set(value) = prefs.edit().putString(KEY_REGISTERED_USER, value).apply()

    /** Käsin annettu Testo Smart -palvelimen osoite. */
    var testoHost: String?
        get() = prefs.getString(KEY_TESTO_HOST, null)
        set(value) = prefs.edit().putString(KEY_TESTO_HOST, value).apply()

    /** Viimeisin löydetty Testo Smart -osoite. */
    var lastTestoHost: String?
        get() = prefs.getString(KEY_LAST_TESTO_HOST, null)
        set(value) = prefs.edit().putString(KEY_LAST_TESTO_HOST, value).apply()

    /** Kylmäaine. */
    var refrigerant: String
        get() = prefs.getString(KEY_REFRIGERANT, "R410A") ?: "R410A"
        set(value) = prefs.edit().putString(KEY_REFRIGERANT, value).apply()

    /** Kompressorin sähkösyöttö: 1 vaihe tai 3 vaihe. */
    var supplyPhaseName: String
        get() = prefs.getString(KEY_SUPPLY_PHASE, "ThreePhase") ?: "ThreePhase"
        set(value) = prefs.edit().putString(KEY_SUPPLY_PHASE, value).apply()

    /** Anturin roolit sarjanumeron mukaan (roolin nimi). */
    fun roleOf(serial: String): String? = prefs.getString("$KEY_ROLE_PREFIX$serial", null)

    /** Tallentaa anturin roolin. */
    fun saveRole(serial: String, role: String) {
        prefs.edit().putString("$KEY_ROLE_PREFIX$serial", role).apply()
    }

    /**
     * Tallennetut kanavakohtaiset roolit.
     *
     * Avain: `sarja#kanava`, arvo: roolin nimi.
     */
    fun channelRoles(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        val all = prefs.all
        all.forEach { (key, value) ->
            if (!key.startsWith(KEY_CHANNEL_ROLE_PREFIX)) return@forEach
            val role = value as? String ?: return@forEach
            result[key.removePrefix(KEY_CHANNEL_ROLE_PREFIX)] = role
        }
        return result
    }

    /** Tallentaa kanavakohtaisen roolin. */
    fun saveChannelRole(channelKey: String, role: String) {
        prefs.edit().putString("$KEY_CHANNEL_ROLE_PREFIX$channelKey", role).apply()
    }

    // ------------------------------------------------------------ sessio

    /** Nykyinen access token. */
    override suspend fun accessToken(): String? = accessToken

    /** Nykyinen refresh token. */
    override suspend fun refreshToken(): String? = refreshToken

    /** Tallentaa uudet tunnukset (istunnon uudistus). */
    override suspend fun saveSessionTokens(accessToken: String, refreshToken: String) {
        prefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .apply()
    }

    /** Käyttäjä, jolle laite on rekisteröity. */
    override suspend fun registeredUser(): String? = registeredUser

    /** Tallentaa rekisteröinnin tuloksen (avain, tunnus ja käyttäjä). */
    override suspend fun saveDeviceRegistration(
        registration: DeviceRegistration,
        user: String?,
    ) {
        prefs.edit()
            .putString(KEY_DEVICE_KEY, registration.deviceKey)
            .putString(KEY_DEVICE_ID, registration.deviceId)
            .putString(KEY_REGISTERED_USER, user)
            .apply()
    }

    /**
     * Tyhjentää kirjautumisen (laiterekisteröinti säilyy).
     *
     * Poistetaan vain kirjautumistiedot: laitteen avain, rekisteröity
     * käyttäjä, anturiroolit ja Testo-lähde säilyvät, joten uusi käyttäjä
     * pääsee heti mittaamaan.
     */
    fun clearAuth() {
        val editor = prefs.edit()
        SessionKeys.keysToRemove(prefs.all.keys).forEach { key ->
            editor.remove(key)
        }
        editor.apply()
    }

    private companion object {
        const val KEY_ACCESS_TOKEN = "access_token"
        const val KEY_REFRESH_TOKEN = "refresh_token"
        const val KEY_EMAIL = "email"
        const val KEY_DEVICE_KEY = "device_key"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_REGISTERED_USER = "registered_user"
        const val KEY_TESTO_HOST = "testo_host"
        const val KEY_LAST_TESTO_HOST = "last_testo_host"
        const val KEY_REFRIGERANT = "refrigerant"
        const val KEY_SUPPLY_PHASE = "supply_phase"
        const val KEY_ROLE_PREFIX = "role_"
        const val KEY_CHANNEL_ROLE_PREFIX = "channel_role_"
    }
}
