package fi.remonttireitti.r1.store

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import fi.remonttireitti.r1.data.DeviceRegistration
import fi.remonttireitti.r1.data.SessionKeys
import fi.remonttireitti.r1.data.SessionStore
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
class DeviceStore(private val context: Context) : SessionStore {

    private val accessTokenKey = stringPreferencesKey(SessionKeys.ACCESS_TOKEN)
    private val refreshTokenKey = stringPreferencesKey(SessionKeys.REFRESH_TOKEN)
    private val deviceKeyKey = stringPreferencesKey(SessionKeys.DEVICE_KEY)
    private val deviceIdKey = stringPreferencesKey(SessionKeys.DEVICE_ID)
    private val registeredUserKey = stringPreferencesKey(SessionKeys.REGISTERED_USER)
    private val projectIdKey = stringPreferencesKey("project_id")
    private val emailKey = stringPreferencesKey(SessionKeys.EMAIL)
    private val testoHostKey = stringPreferencesKey(SessionKeys.TESTO_HOST)
    private val lastTestoHostKey = stringPreferencesKey(SessionKeys.LAST_TESTO_HOST)
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val shellyHostKey = stringPreferencesKey("shelly_host")
    private val shellySubnetKey = stringPreferencesKey("shelly_subnet")
    private val pressureSourceKey = stringPreferencesKey("pressure_source")
    private val activeMeasurementKey = booleanPreferencesKey("active_measurement")

    /** Onko käyttäjä kirjautunut. */
    val isLoggedIn: Flow<Boolean> = context.deviceDataStore.data
        .map { prefs -> !prefs[accessTokenKey].isNullOrBlank() }

    /** Kirjautuneen käyttäjän sähköpostiosoite. */
    val email: Flow<String?> = context.deviceDataStore.data.map { it[emailKey] }

    /** Kirjautuneen käyttäjän sähköpostiosoite (nykyinen arvo). */
    suspend fun currentEmail(): String? = context.deviceDataStore.data.first()[emailKey]

    /** Aktiivisen projektin id bc-smartappissa. */
    val activeProjectId: Flow<String?> = context.deviceDataStore.data.map { it[projectIdKey] }

    /**
     * Tallennettu teeman valinta.
     *
     * Tyhjä arvo tulkitaan vaaleana teemana.
     */
    val themeMode: Flow<String> = context.deviceDataStore.data.map { it[themeModeKey].orEmpty() }

    /**
     * Tallentaa teeman valinnan.
     *
     * @param mode teeman nimi (`LIGHT` tai `DARK`)
     */
    suspend fun setThemeMode(mode: String) {
        context.deviceDataStore.edit { prefs ->
            prefs[themeModeKey] = mode
        }
    }

    // ------------------------------------------------------------- Shelly

    /**
     * Shelly-mittarin osoite lähiverkossa.
     *
     * Tyhjä arvo tarkoittaa, ettei osoitetta ole asetettu.
     */
    val shellyHost: Flow<String?> = context.deviceDataStore.data.map { it[shellyHostKey] }

    /**
     * Lähiverkko, josta Shelly-mittareita etsitään.
     *
     * Arvo on verkon alkuosa, esimerkiksi `192.168.50`.
     */
    val shellySubnet: Flow<String> = context.deviceDataStore.data.map {
        it[shellySubnetKey] ?: DEFAULT_SHELLY_SUBNET
    }

    /**
     * Tallentaa Shelly-mittarin osoitteen.
     *
     * @param host mittarin IP-osoite tai null, jolloin osoite poistetaan
     */
    suspend fun setShellyHost(host: String?) {
        context.deviceDataStore.edit { prefs ->
            val cleaned = host?.trim()?.takeIf { it.isNotEmpty() }
            if (cleaned == null) prefs.remove(shellyHostKey) else prefs[shellyHostKey] = cleaned
        }
    }

    /**
     * Painelähde, kun Testo-paineanturi on paikallaan.
     *
     * Arvo on `Testo` tai `Esp32`.
     */
    val pressureSource: Flow<String?> = context.deviceDataStore.data.map { it[pressureSourceKey] }

    /** Tallentaa painelähteen. */
    suspend fun setPressureSource(name: String) {
        context.deviceDataStore.edit { prefs ->
            prefs[pressureSourceKey] = name
        }
    }

    /**
     * Tallentaa lähiverkon, jota skannataan.
     *
     * @param subnet verkon alkuosa, esimerkiksi `192.168.50`
     */
    suspend fun setShellySubnet(subnet: String) {
        context.deviceDataStore.edit { prefs ->
            val cleaned = subnet.trim().trimEnd('.').ifEmpty { DEFAULT_SHELLY_SUBNET }
            prefs[shellySubnetKey] = cleaned
        }
    }

    /** Tallentaa kirjautumistiedot. */
    suspend fun saveAuth(email: String, response: SupabaseAuthResponse) {
        context.deviceDataStore.edit { prefs ->
            prefs[accessTokenKey] = response.accessToken
            prefs[refreshTokenKey] = response.refreshToken
            prefs[emailKey] = email
        }
    }

    /** Tallentaa uudet tunnukset (istunnon uudistus). */
    override suspend fun saveSessionTokens(accessToken: String, refreshToken: String) {
        context.deviceDataStore.edit { prefs ->
            prefs[accessTokenKey] = accessToken
            prefs[refreshTokenKey] = refreshToken
        }
    }

    /** Käyttäjä, jolle laite on rekisteröity. */
    override suspend fun registeredUser(): String? =
        context.deviceDataStore.data.first()[registeredUserKey]

    /**
     * Tallentaa rekisteröinnin tuloksen: laitteen avain, tunnus ja käyttäjä,
     * jolle laite rekisteröitiin.
     */
    override suspend fun saveDeviceRegistration(
        registration: DeviceRegistration,
        user: String?,
    ) {
        context.deviceDataStore.edit { prefs ->
            prefs[deviceKeyKey] = registration.deviceKey
            prefs[deviceIdKey] = registration.deviceId
            if (user == null) prefs.remove(registeredUserKey) else prefs[registeredUserKey] = user
        }
    }

    /** Hakee kirjautumisen refresh tokenin. */
    override suspend fun refreshToken(): String? =
        context.deviceDataStore.data.first()[refreshTokenKey]

    /** Asettaa aktiivisen projektin. */
    suspend fun setActiveProject(projectId: String?) {
        context.deviceDataStore.edit { prefs ->
            if (projectId == null) prefs.remove(projectIdKey) else prefs[projectIdKey] = projectId
        }
    }

    /** Hakee kirjautumisen access tokenin. */
    override suspend fun accessToken(): String? =
        context.deviceDataStore.data.first()[accessTokenKey]

    /** Hakee laitteen `device_key`:n. */
    suspend fun deviceKey(): String? = context.deviceDataStore.data.first()[deviceKeyKey]

    /** Hakee rekisteröidyn laitteen id:n. */
    suspend fun deviceId(): String? = context.deviceDataStore.data.first()[deviceIdKey]

    // ---------------------------------------------------- mittauksen tila

    /**
     * Onko mittaus ollut käynnissä.
     *
     * Käytetään sähkökatkon jälkeen: käynnistys tietää, että mittaus oli
     * käynnissä, vaikka prosessi oli kokonaan sammunut.
     */
    suspend fun isMeasurementActive(): Boolean =
        context.deviceDataStore.data.first()[activeMeasurementKey] ?: false

    /**
     * Tallentaa mittauksen käynnistilan.
     *
     * @param active onko mittaus käynnissä
     */
    suspend fun setMeasurementActive(active: Boolean) {
        context.deviceDataStore.edit { prefs ->
            prefs[activeMeasurementKey] = active
        }
    }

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

    /**
     * Tallentaa kanavakohtaisen mittauspaikan.
     *
     * @param key kanavan avain (`sarja#kanava`)
     * @param slotId paikan tunnus (esim. `suction_line_2`) tai null, jolloin
     *   sidonta poistetaan
     */
    suspend fun saveChannelSlot(key: String, slotId: String?) {
        context.deviceDataStore.edit { prefs ->
            val name = slotKey(key)
            if (slotId.isNullOrBlank()) {
                prefs.remove(stringPreferencesKey(name))
            } else {
                prefs[stringPreferencesKey(name)] = slotId
            }
        }
    }

    /**
     * Hakee tallennetut kanavakohtaiset mittauspaikat.
     *
     * Avain: `sarja#kanava`, arvo: paikan tunnus.
     */
    suspend fun channelSlots(): Map<String, String> {
        val prefs = context.deviceDataStore.data.first()
        val result = mutableMapOf<String, String>()
        prefs.asMap().forEach { (key, value) ->
            val name = key.name
            if (!name.startsWith(SLOT_PREFIX)) return@forEach
            val slot = value as? String ?: return@forEach
            result[name.removePrefix(SLOT_PREFIX)] = slot
        }
        return result
    }

    /**
     * Poistaa kirjautumisen (mutta säilyttää laitteen rekisteröinnin).
     *
     * Poistetaan vain kirjautumistiedot: laitteen avain, rekisteröity
     * käyttäjä, anturiroolit ja Testo-lähde säilyvät, joten uusi käyttäjä
     * pääsee heti mittaamaan.
     */
    suspend fun clearAuth() {
        context.deviceDataStore.edit { prefs ->
            val names = prefs.asMap().keys.map { it.name }
            SessionKeys.keysToRemove(names).forEach { name ->
                prefs.remove(stringPreferencesKey(name))
            }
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
        const val ROLE_PREFIX = SessionKeys.ROLE_PREFIX

        /** Etuliite mittauspaikkojen tallennusavaimille. */
        const val SLOT_PREFIX = SessionKeys.CHANNEL_SLOT_PREFIX

        /** Oletuslähiverkko Shelly-mittareiden etsimiseen. */
        const val DEFAULT_SHELLY_SUBNET = "192.168.50"

        /** Muodostaa roolin tallennusavaimen. */
        fun roleKey(key: String): String = ROLE_PREFIX + key

        /** Muodostaa mittauspaikan tallennusavaimen. */
        fun slotKey(key: String): String = SLOT_PREFIX + key
    }
}
