package fi.remonttireitti.r1

import android.app.Application
import fi.remonttireitti.r1.store.DeviceStore
import fi.remonttireitti.r1.data.SupabaseClient
import fi.remonttireitti.r1.device.DeviceIdentity

/**
 * Sovelluksen globaalit riippuvuudet.
 *
 * Yksinkertainen palveluntarjoaja (service locator) riittää: sovelluksessa on
 * yksi API-asiakas, yksi laitevarasto ja yksi laitetunnus.
 */
class R1Application : Application() {

    /** Laitteen vakaa tunnus (erottaa tabletit toisistaan bc-smartappissa). */
    val deviceIdentity: DeviceIdentity by lazy { DeviceIdentity(this) }

    /** Kirjautumisen ja laiterekisteröinnin tallennus. */
    val deviceStore: DeviceStore by lazy { DeviceStore(this) }

    /** Asiakas bc-smartappin Supabase-rajapintaan. */
    val supabaseClient: SupabaseClient by lazy {
        SupabaseClient(
            baseUrl = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            deviceIdentity = deviceIdentity,
        )
    }

    companion object {
        /** Oletusarvo: Workerin paikallinen dev-osoite. */
        const val DEFAULT_API_BASE = "http://10.0.2.2:8787"
    }
}
