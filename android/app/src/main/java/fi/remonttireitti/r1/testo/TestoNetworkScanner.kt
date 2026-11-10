package fi.remonttireitti.r1.testo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket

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
 * tabletin oma /24-verkko ja katsotaan, millä koneella portti `54000` on
 * auki ja palvelee Testo Smart -dataa.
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
     * Etsii verkkosta Testo Smart -palvelimen.
     *
     * @param localIp tabletin oma IPv4-osoite
     * @param probe tarkistaa onko osoitteessa Testo Smart (HTTP-vastaus)
     * @param concurrency rinnakkaisia yhteydenottoja
     * @return löydetty osoite tai null
     */
    suspend fun find(
        localIp: String,
        concurrency: Int = 32,
        probe: suspend (String) -> Boolean = { host ->
            isPortOpen(host) && fetchLooksLikeTesto(host)
        },
    ): String? {
        val hosts = candidates(localIp)
        if (hosts.isEmpty()) return null

        return coroutineScope {
            val found = CompletableDeferred<String?>()
            val semaphore = Semaphore(concurrency)

            val job = launch(Dispatchers.IO) {
                hosts.forEach { host ->
                    launch {
                        semaphore.withPermit {
                            if (found.isCompleted) return@withPermit
                            if (probe(host)) found.complete(host)
                        }
                    }
                }
            }

            val result = found.await()
            // Lopeta heti kun löytyi - ei tarvitse käydä läpi koko verkkoa.
            job.cancel()
            result
        }
    }

    /**
     * Onko osoitteessa Testo Smart -palvelin (tarkistetaan HTTP-vastaus).
     */
    private suspend fun fetchLooksLikeTesto(host: String): Boolean = runCatching {
        val url = java.net.URL("http://$host:$SCAN_PORT/api/data/live")
        val connection = url.openConnection() as? java.net.HttpURLConnection ?: return false
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = CONNECT_TIMEOUT_MS
        connection.requestMethod = "GET"
        try {
            if (connection.responseCode != 200) return false
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            // Testo Smartin datassa on vähintään yksi anturi ja DeviceId.
            val data = TestoLiveParser.parse(body)
            data.probes.isNotEmpty()
            } finally {
            connection.disconnect()
        }
    }.getOrDefault(false)
}
