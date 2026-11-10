package fi.remonttireitti.r1.store

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import fi.remonttireitti.r1.data.DeviceRegistration
import fi.remonttireitti.r1.data.SupabaseAuthResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.deviceDataStore by preferencesDataStore(name = "r1_device")

/**
 * Tabletin tunnusten tallennus.
 *
 * Säilyttää:
 *  - Supabase-kirjautumisen access- ja refresh-tokenin
 *  - bc-smartappiin rekisteröidyn laitteen `device_key`:n
 *  - aktiivisen mittausprojektin tunnuksen bc-smartappissa
 *  - Testo Smart -sovelluksen osoitteen (käsin annettu ja viimeisin löydetty)
 *
 * HUOM: tämä luokka käyttää AndroidX DataStorea, joten sitä ei jaeta
 * legacy-moduuliin (Android 4.4). Legacyversio tallentaa samat tiedot
 * SharedPreferencesilla.
 */
class DeviceStore(private val context: Context) {

    private val accessTokenKey = stringPreferencesKey("access_token")
    private val refreshTokenKey = stringPreferencesKey("refresh_token")
    private val deviceKeyKey = stringPreferencesKey("device_key")
    private val deviceIdKey = stringPreferencesKey("device_id")
    private val projectIdKey = stringPreferencesKey("project_id")
    private val emailKey = stringPreferencesKey("email")
    private val testoHostKey = stringPreferencesKey("testo_host")
    private val lastTestoHostKey = stringPreferencesKey("last_testo_host")

    /** Onko käyttäjä kirjautunut. */
    val isLoggedIn: Flow<Boolean> = context.deviceDataStore.data
        .map { prefs -> !prefs[accessTokenKey].isNullOrBlank() }

    /** Kirjautuneen käyttäjän sähköpostiosoite. */
    val email: Flow<String?> = context.deviceDataStore.data.map { it[emailKey] }

    /** Aktiivisen projektin id bc-smartappissa. */
    val activeProjectId: Flow<String?> = context.deviceDataStore.data.map { it[projectIdKey] }

    /** Tallentaa kirjautumistiedot. */
    suspend fun saveAuth(email: String, response: SupabaseAuthResponse) {
        context.deviceDataStore.edit { prefs ->
            prefs[accessTokenKey] = response.accessToken
            prefs[refreshTokenKey] = response.refreshToken
            prefs[emailKey] = email
        }
    }

    /**
     * Tallentaa uusitut tunnukset (istunnon virkistys).
     *
     * Sähköpostiosoitetta ei tarvita, koska se säilyy ennallaan.
     */
    suspend fun saveTokens(response: SupabaseAuthResponse) {
        context.deviceDataStore.edit { prefs ->
            prefs[accessTokenKey] = response.accessToken
            prefs[refreshTokenKey] = response.refreshToken
        }
    }

    /** Hakee kirjautumisen refresh tokenin. */
    suspend fun refreshToken(): String? = context.deviceDataStore.data.first()[refreshTokenKey]

    /** Tallentaa rekisteröidyn laitteen tiedot. */
    suspend fun saveDevice(registration: DeviceRegistration) {
        context.deviceDataStore.edit { prefs ->
            prefs[deviceKeyKey] = registration.deviceKey
            prefs[deviceIdKey] = registration.deviceId
        }
    }

    /** Asettaa aktiivisen projektin. */
    suspend fun setActiveProject(projectId: String?) {
        context.deviceDataStore.edit { prefs ->
            if (projectId == null) prefs.remove(projectIdKey) else prefs[projectIdKey] = projectId
        }
    }

    /** Hakee kirjautumisen access tokenin. */
    suspend fun accessToken(): String? = context.deviceDataStore.data.first()[accessTokenKey]

    /** Hakee laitteen `device_key`:n. */
    suspend fun deviceKey(): String? = context.deviceDataStore.data.first()[deviceKeyKey]

    /** Hakee rekisteröidyn laitteen id:n. */
    suspend fun deviceId(): String? = context.deviceDataStore.data.first()[deviceIdKey]

    // ------------------------------------------------------------ Testo Smart

    /**
     * Tallentaa käsin annetun Testo Smart -palvelimen osoitteen.
     *
     * Tyhjä arvo poistaa käsin annetun osoitteen ja palauttaa sovelluksen
     * automaattiseen hakuun.
     */
    suspend fun setTestoHost(host: String?) {
        context.deviceDataStore.edit { prefs ->
            val cleaned = host?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) prefs.remove(testoHostKey) else prefs[testoHostKey] = cleaned
        }
    }

    /** Hakee käsin annetun Testo Smart -palvelimen osoitteen. */
    suspend fun testoHost(): String? = context.deviceDataStore.data.first()[testoHostKey]

    /**
     * Tallentaa viimeisimmän löydetyn Testo Smart -osoitteen.
     *
     * Tarvitaan, koska Testo Smart ei lähetä discovery-broadcastia mittauksen
     * aikana - tallennettu osoite mahdollistaa yhteyden myös silloin.
     */
    suspend fun saveLastTestoHost(host: String) {
        context.deviceDataStore.edit { prefs ->
            prefs[lastTestoHostKey] = host
        }
    }

    /** Hakee viimeisimmän löydetyn Testo Smart -osoitteen. */
    suspend fun lastTestoHost(): String? = context.deviceDataStore.data.first()[lastTestoHostKey]

    // --------------------------------------------------------- anturiroolit

    /**
     * Tallentaa kanavakohtaisen roolin.
     *
     * @param key kanavan avain (`sarja#kanava`)
     * @param role roolin nimi
     */
    suspend fun saveChannelRole(key: String, role: String) {
        context.deviceDataStore.edit { prefs ->
            prefs[stringPreferencesKey(roleKey(key))] = role
        }
    }

    /**
     * Hakee tallennetut kanavakohtaiset roolit.
     *
     * Avain: `sarja#kanava`, arvo: roolin nimi.
     */
    suspend fun channelRoles(): Map<String, String> {
        val prefs = context.deviceDataStore.data.first()
        val result = mutableMapOf<String, String>()
        prefs.asMap().forEach { (key, value) ->
            val name = key.name
            if (!name.startsWith(ROLE_PREFIX)) return@forEach
            val role = value as? String ?: return@forEach
            result[name.removePrefix(ROLE_PREFIX)] = role
        }
        return result
    }

    /** Poistaa kirjautumisen (mutta säilyttää laitteen rekisteröinnin). */
    suspend fun clearAuth() {
        context.deviceDataStore.edit { prefs ->
            prefs.remove(accessTokenKey)
            prefs.remove(refreshTokenKey)
            prefs.remove(emailKey)
        }
    }

    /** Poistaa kaiken, myös laitteen rekisteröinnin. */
    suspend fun clearAll() {
        context.deviceDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private companion object {
        /** Etuliite roolien tallennusavaimille. */
        const val ROLE_PREFIX = "role_"

        /** Muodostaa roolin tallennusavaimen. */
        fun roleKey(key: String): String = ROLE_PREFIX + key
    }
}
