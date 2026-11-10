package fi.remonttireitti.r1.device

import android.content.Context
import android.provider.Settings
import java.security.MessageDigest
import java.util.UUID

/**
 * Tabletin vakaa laitetunnus.
 *
 * Tunnus on koko laitteen elinikän mittainen ja sama kaikilla asennuksilla.
 * Se erottaa laitteet toisistaan bc-smartappissa, jotta voidaan seurata,
 * kumpi tabletti mittasi mitäkin kohdetta.
 *
 * Muodostus:
 *   TAB-<sha256(ANDROID_ID + sovellustunnus)>-<8 merkkiä>
 *
 * `ANDROID_ID` on Androidin antama laitteen tunnus, joka säilyy
 * sovelluksen päivitysten ja uudelleenkäynnistysten yli. Yhdistämme siihen
 * oman sovellustunnuksemme, jotta eri sovellukset eivät törmää.
 *
 * HUOM: laitteen nollaaminen (factory reset) vaihtaa ANDROID_ID:n, ja silloin
 * tabletti rekisteröidään bc-smartappiin uudelleen. Muuten tunnus pysyy samana.
 */
class DeviceIdentity(private val context: Context) {

    /**
     * Vakaa laitetunnus, esim. "TAB-9f2c1a4b-3d7e5f10".
     *
     * Johdetaan yksinomaan `ANDROID_ID`:stä ja sovellustunnuksesta, joten
     * tunnus on sama kaikilla asennuksilla ja sovelluksen päivityksillä.
     */
    val hardwareId: String by lazy { computeHardwareId() }

    /**
     * Lyhyt ihmisluettava tunnus, esim. "3D7E5F10".
     *
     * Johdetaan samasta digestistä kuin `hardwareId`, joten se on vakaa.
     */
    val instanceId: String by lazy { computeHardwareId().substringAfter('-').uppercase() }

    /** Lyhyt ihmisluettava kuvaus, esim. "R1-tabletti 3D7E5F10". */
    val displayName: String by lazy { "R1-tabletti $instanceId" }

    /**
     * Laitteen Android-versio ja sovelluksen versio yhteen merkkijonona.
     */
    val firmwareVersion: String by lazy {
        "${android.os.Build.VERSION.RELEASE}-r1"
    }

    private fun computeHardwareId(): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID,
        ) ?: UUID.randomUUID().toString()

        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$APP_NAMESPACE$androidId".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        return "TAB-${digest.take(8)}-${instanceId}"
    }

    companion object {
        /** Sovelluksen tunnus, joka erottaa tämän sovelluksen muista. */
        private const val APP_NAMESPACE = "fi.remonttireitti.r1"
    }
}
