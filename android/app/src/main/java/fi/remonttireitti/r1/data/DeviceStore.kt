package fi.remonttireitti.r1.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
 */
class DeviceStore(private val context: Context) {

    private val accessTokenKey = stringPreferencesKey("access_token")
    private val refreshTokenKey = stringPreferencesKey("refresh_token")
    private val deviceKeyKey = stringPreferencesKey("device_key")
    private val deviceIdKey = stringPreferencesKey("device_id")
    private val projectIdKey = stringPreferencesKey("project_id")
    private val emailKey = stringPreferencesKey("email")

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

    /** Hakei kirjautumisen access tokenin. */
    suspend fun accessToken(): String? = context.deviceDataStore.data.first()[accessTokenKey]

    /** Hakee laitteen `device_key`:n. */
    suspend fun deviceKey(): String? = context.deviceDataStore.data.first()[deviceKeyKey]

    /** Hakee rekisteröidyn laitteen id:n. */
    suspend fun deviceId(): String? = context.deviceDataStore.data.first()[deviceIdKey]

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
}
