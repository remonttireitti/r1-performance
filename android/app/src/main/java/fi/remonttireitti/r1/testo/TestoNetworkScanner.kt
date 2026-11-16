package fi.remonttireitti.r1.testo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections

/**
 * Testo Smart -anturi, joka löytyi palvelimelta.
 *
 * @param model anturin malli, esimerkiksi T115i
 * @param serial anturin sarjanumero
 */
data class TestoProbe(
    val model: String,
    val serial: String,
)

/**
 * Lähiverkosta löytynyt Testo Smart -sovellus.
 *
 * Kun lähiverkossa on kaksi Testo Smart -sovellusta, ne erotetaan toisistaan
 * anturien avulla: kummallakin palvelimella on oma anturivalikoimansa. Ilman
 * tätä tietoa käyttäjä ei voi tietää, kummasta palvelimesta mittaus tulee.
 *
 * @param host palvelimen IP-osoite
 * @param appVersion Testo Smart -sovelluksen versio
 * @param probes palvelimen anturit
 */
data class TestoCandidate(
    val host: String,
    val appVersion: String?,
    val probes: List<TestoProbe>,
) {
    /** Anturien mallit ilman duplikaatteja. */
    val probeModels: List<String> get() = probes.map { it.model }.distinct().sorted()

    /** Yhteenveto käyttöliittymää varten: osoite, anturit ja versio. */
    val label: String
        get() = buildString {
            append(host)
            val models = probeModels
            if (models.isNotEmpty()) append(" · ").append(models.joinToString(", "))
            if (!appVersion.isNullOrBlank()) append(" · v").append(appVersion)
        }
}

/**
 * Lähiverkon skannaus Testo Smart -palvelimen löytämiseksi.
 *
 * ## Miksi tarvitaan
 *
 * Testo Smart löytyy normaalisti discovery-broadcastista (:53955), mutta
 * broadcastit voivat olla estettyjä:
 *  - iOS-sovellukset eivät välttämättä lähetä broadcastia kaikissa verkoissa,
 *  - monissa wLAN-ympäristöissä (AP-isolointi, 4G-modeemit) broadcastit
 *    estetään kokonaan.
 *
 * Silloin tabletin oma osoite ei tavoita Testo Smartia. Tässä skannataan
 * tabletin oma /24-verkko ja katsotaan, millä koneilla portti `54000` on
 * auki ja palvelee Testo Smart -dataa.
 *
 * ## Useita Testo Smart -sovelluksia samassa verkkossa
 *
 * Skannaus palauttaa **kaikki** löydetyt palvelimet, ei vain ensimmäistä.
 * Kahden sovelluksen tapauksessa käyttäjä valitsee oikean, jotta mittaus ei
 * peri väärän laitteen arvoja. Valinta on käyttäjän vastuulla myös siksi, että
 * väärä osoite ei jää tallennettuun välimuistiin.
 *
 * Skannaus tehdään harvoin ja vain kun mitään muuta ei ole löytynyt, joten
 * se ei kuormita verkkoa.
 */
object TestoNetworkScanner {

    /** Portti, jossa Testo Smartin HTTP-palvelin on. */
    const val SCAN_PORT = 54000

    /** Yhteydenottoaika per isäntä (ms). */
    const val CONNECT_TIMEOUT_MS = 400

    /**
     * Luo ehdokkaat skannattaviksi osoitteiksi.
     *
     * @param localIp tabletin oma IPv4-osoite lähiverkossa
     * @return /24-verkon muut osoitteet (255 kuitenkin jätetään pois)
     */
    fun candidates(localIp: String): List<String> {
        val parts = localIp.trim().split('.')
        if (parts.size != 4) return emptyList()
        if (parts.any { it.toIntOrNull() == null }) return emptyList()

        val prefix = parts.take(3).joinToString(".")
        return (1..254).map { "$prefix.$it" }
    }

    /**
     * Onko annetussa osoitteessa Testo Smartin HTTP-palvelin.
     *
     * @param port avattu yhteys, jos sellainen löytyi
     */
    fun isPortOpen(host: String, port: Int = SCAN_PORT): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            true
        }
    }.getOrDefault(false)

    /**
     * Etsii verkkosta **kaikki** Testo Smart -palvelimet.
     *
     * Skannaus käy koko /24-verkon läpi, jotta käyttäjä näkee myös
     * verkkossa olevat muut Testo Smart -sovellukset. Aiemmin skannaus
     * palautti vain ensimmäisen löydön, jolloin tabletti saattoi liittyä
     * väärän laitteen Testo Smart -sovellukseen.
     *
     * @param localIp tabletin oma IPv4-osoite
     * @param concurrency rinnakkaisia yhteydenottoja
     * @param probe lukee osoitteen palvelimen tiedot
     * @return löydetyt palvelimet osoitejärjestyksessä
     */
    suspend fun findAll(
        localIp: String,
        concurrency: Int = 32,
        probe: suspend (String) -> TestoCandidate? = { readCandidate(it) },
    ): List<TestoCandidate> {
        val hosts = candidates(localIp)
        if (hosts.isEmpty()) return emptyList()

        val found = Collections.synchronizedList(mutableListOf<TestoCandidate>())
        val semaphore = Semaphore(concurrency)

        coroutineScope {
            val job = launch(Dispatchers.IO) {
                hosts.forEach { host ->
                    launch {
                        semaphore.withPermit {
                            val candidate = probe(host)
                            if (candidate != null) found.add(candidate)
                        }
                    }
                }
            }
            // Odotetaan koko verkko läpi: lista on hyödyllisempi kuin
            // ensimmäinen osuma, kun verkkossa on useita sovelluksia.
            job.join()
        }
        return found.sortedBy { it.host }
    }

    /**
     * Lukee osoitteen Testo Smart -palvelimen tiedot.
     *
     * Palvelimelta saadaan versio ja anturit, joilla eri sovellukset
     * erotetaan toisistaan.
     */
    private suspend fun readCandidate(host: String): TestoCandidate? = runCatching {
        if (!isPortOpen(host)) return null
        val url = java.net.URL("http://$host:$SCAN_PORT/api/data/live")
        val connection = url.openConnection() as? java.net.HttpURLConnection ?: return null
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = CONNECT_TIMEOUT_MS
        connection.requestMethod = "GET"
        try {
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            // Testo Smartin datassa on vähintään yksi anturi ja sovelluksen versio.
            val data = TestoLiveParser.parse(body)
            if (data.probes.isEmpty()) {
                null
            } else {
                TestoCandidate(
                    host = host,
                    appVersion = data.appVersion,
                    probes = data.probes.map { TestoProbe(it.deviceId, it.serial) },
                )
            }
        } finally {
            connection.disconnect()
        }
    }.getOrDefault(null)
}
