package fi.remonttireitti.r1.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.URL

/**
 * Palvelimella julkaistu sovellusversio.
 *
 * Tiedot tulevat verkkosivun `manifest.json`-tiedostosta, jonka julkaisutyö
 * kirjoittaa aina uusimmasta APK:sta. Sovellus vertaa tätä omaan
 * asennettuun versioonsa ja ilmoittaa, jos uusempi versio on saatavilla.
 *
 * @param versionName julkaistu versionumerotunnus (esim. "1.0.34")
 * @param apkUrl ladattavan APK-tiedoston osoite
 * @param sizeBytes APK-tiedoston koko tavuina
 * @param notes päivityksen pääkohdat (valinnainen)
 * @param publishedAt julkaisuajankohta (valinnainen)
 * @param sha256 APK-tiedoston SHA-256-tarkistussumma (valinnainen; ilman sitä ei asenneta)
 */
data class AppUpdateInfo(
    val versionName: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val notes: String?,
    val publishedAt: String?,
    val sha256: String? = null,
)

/**
 * Päivitystiedon lähde.
 *
 * Rajapinta mahdollistaa vaihtaa verkkohaku omaksi toteutukseksi
 * (esimerkiksi testissä), jotta vertailulogiikka voidaan testata ilman
 * verkkoa.
 */
interface UpdateInfoSource {
    /**
     * Hakee palvelimella julkaistun version tiedot.
     *
     * @return tiedot tai null, jos haku epäonnistui
     */
    suspend fun fetch(): AppUpdateInfo?
}

/**
 * Versioiden vertailu osa kerrallaan.
 *
 * "1.0.34" on uudempi kuin "1.0.33", koska viimeinen osa on suurempi.
 * Osat, joissa on pelkkiä numeroita, vertaillaan numeroina, joten
 * "1.10.0" on uurempi kuin "1.9.0". Muut osat vertaillaan sanallisesti.
 *
 * Vertailu on varovainen: jos jokin osa on numero ja toinen tekstiä, ei
 * uutta versiota ilmoiteta, koska järjestystä ei voi päätellä. Tyhjä tai
 * virheellinen versionumerotunnus ei kaada mitään eikä koskaan ilmoita
 * turhaa päivitystä.
 */
object AppVersion {

    /**
     * Onko palvelimella oleva versio uudempi kuin asennettu.
     *
     * Tyhjä tai virheellinen arvo ei kaadu: vertailu palauttaa yksinkertaisesti
     * sen, ettei uutta versiota ole saatavilla.
     *
     * @param remote palvelimella oleva versionumerotunnus
     * @param local asennettu versionumerotunnus
     * @return true, jos remote on uudempi
     */
    fun isNewer(remote: String, local: String): Boolean {
        if (remote.isBlank() || local.isBlank()) return false
        val remoteParts = parts(remote)
        val localParts = parts(local)
        if (remoteParts.isEmpty() || localParts.isEmpty()) return false
        val count = maxOf(remoteParts.size, localParts.size)
        for (index in 0 until count) {
            val remotePart = remoteParts.getOrNull(index) ?: "0"
            val localPart = localParts.getOrNull(index) ?: "0"
            // null = ei voida päätellä järjestystä, joten päivitystä ei tarjota.
            val result = compareParts(remotePart, localPart) ?: return false
            if (result != 0) return result > 0
        }
        return false
    }

    /** Jaetaan versionumerotunnus osiin (esim. "1.0.34" -> ["1", "0", "34"]). */
    private fun parts(version: String): List<String> =
        version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * Vertaillaan kahta osaa: numerot numeroina, muut sanallisina.
     *
     * @return vertailun tulos tai null, jos osia ei voi verrata
     */
    private fun compareParts(a: String, b: String): Int? {
        val aNumber = a.toLongOrNull()
        val bNumber = b.toLongOrNull()
        return when {
            aNumber != null && bNumber != null -> aNumber.compareTo(bNumber)
            aNumber == null && bNumber == null -> a.compareTo(b)
            // Toinen osa on numero ja toinen tekstiä: järjestystä ei tiedetä.
            else -> null
        }
    }
}

/**
 * Hakee verkkosivulta julkaistun version tiedot.
 *
 * Käytetään HttpURLConnectionia aivan kuten `data/SupabaseClient.kt`, jotta
 * sama koodi toimii myös vanhoilla Android-laitteilla. Virhetilanteessa
 * palautetaan hiljaa null: päivityksen tarkistus ei saa kaataa sovellusta eikä
 * häiritä mittausta.
 *
 * @param baseUrl verkkosivun perustaosoite
 */
class AppUpdateClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
) : UpdateInfoSource {

    /**
     * Hakee `manifest.json`-tiedoston ja parsii sen.
     *
     * @return päivitystiedot tai null, jos haku tai parsinta epäonnistui
     */
    override suspend fun fetch(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val body = download()
        if (body.isNullOrBlank()) return@withContext null
        val info = parse(body) ?: return@withContext null
        // Manifestissa oleva polku voi olla suhteellinen, jolloin se
        // yhdistetään perusosoitteeseen.
        info.copy(apkUrl = resolveApkUrl(baseUrl, info.apkUrl))
    }

    /**
     * Lataa manifest-tiedoston rungon.
     *
     * @return rungon teksti tai null, jos lataus epäonnistui
     */
    private fun download(): String? {
        var connection: HttpURLConnection? = null
        return try {
            // Manifesti haetaan aina samasta polusta: ${baseUrl}/r1-mittari/manifest.json
            connection = (URL(baseUrl.trimEnd('/') + MANIFEST_PATH).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            // Verkkohäiriö tai puolueeton vastaus: päivitystieto jää puuttuvaksi.
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {

        /** Julkaistun version oletusosoite. */
        const val DEFAULT_BASE_URL = "https://bestcool.eu"

        /** Manifest-tiedoston polku verkkosivulla. */
        const val MANIFEST_PATH = "/r1-mittari/manifest.json"

        /** Yhteyden avausaikais. */
        private const val CONNECT_TIMEOUT_MS = 10_000

        /** Vastauksen lukuaika. */
        private const val READ_TIMEOUT_MS = 10_000

        /** JSON-jäsentäjä. */
        private val jsonParser = Json

        /**
         * Yhdistää manifestin `apkUrl`-kentän perusosoitteen kanssa.
         *
         * Julkaisutyö kirjoittaa kenttään suhteellisen polun
         * (esimerkiksi "/r1-mittari/app-1.0.34.apk"), jolloin se yhdistetään
         * perusosoitteeseen. Absoluuttinen http- tai https-osoite käytetään
         * sellaisenaan.
         *
         * Puhdas funktio: sitä voi käyttää ja testata ilman verkkoa.
         *
         * @param baseUrl perusosoite (loppu-"/" poistetaan)
         * @param apkUrl manifestin polku tai absoluuttinen osoite
         * @return käyttökelpoinen osoite
         */
        fun resolveApkUrl(baseUrl: String, apkUrl: String): String {
            val clean = apkUrl.trim()
            if (clean.isBlank()) return ""
            if (clean.startsWith("http")) return clean
            return baseUrl.trimEnd('/') + "/" + clean.trimStart('/')
        }

        /**
         * Parsii manifest-tiedoston sisällön.
         *
         * Tämä on puhdas funktio, joten sitä voi testata ilman verkkoa.
         * Puuttuville kentille käytetään turvallista oletusta. Jos
         * versionumerotunnus puuttuu, palautetaan null: ilman sitä ei tiedetä,
         * mitä versiota verrataan.
         *
         * @param json manifest-tiedoston sisältö
         * @return päivitystiedot tai null, jos sisältö ei kelpaa
         */
        fun parse(json: String): AppUpdateInfo? {
            val element = runCatching { jsonParser.parseToJsonElement(json) }.getOrNull()
                ?: return null
            val obj = element as? JsonObject ?: return null

            val version = obj.stringOrNull("versionName").orEmpty().trim()
            if (version.isBlank()) return null

            return AppUpdateInfo(
                versionName = version,
                apkUrl = obj.stringOrNull("apkUrl").orEmpty().trim(),
                sizeBytes = obj.longOrNull("sizeBytes") ?: 0L,
                notes = obj.stringOrNull("notes")?.trim()?.takeIf { it.isNotEmpty() },
                publishedAt = obj.stringOrNull("publishedAt")?.trim()?.takeIf { it.isNotEmpty() },
                sha256 = obj.stringOrNull("sha256")?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        /** Lukee JSON-objektin kentän tekstinä (null, jos kenttä puuttuu). */
        private fun JsonObject.stringOrNull(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull

        /** Lukee JSON-objektin kentän lukuna (0, jos kenttä puuttuu). */
        private fun JsonObject.longOrNull(key: String): Long? =
            (this[key] as? JsonPrimitive)?.longOrNull
    }
}
