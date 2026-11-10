package fi.remonttireitti.r1.testo

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

/**
 * Testo Smart -sovelluksen HTTP-asiakas.
 *
 * Testo ei tarjoa Bluetooth-asiakasrajapintaa, mutta **Testo Smart
 * -sovellus itse** avaa verkkorajapinnan, jota oma sovellus voi lukea.
 * Rajapinta on Teston virallinen ja dokumentoitu:
 *
 *   https://developers.testo.dev/smart/device-to-device/
 *
 * ## Toimintaperiaate
 *
 * 1. **Löytäminen (UDP).** Testo Smart lähettää joka sekunti UDP-broadcastin
 *    porttiin `53955`. Viestissä on sovelluksen IP-osoite verkkossa.
 *    Käytämme tätä tabletin oman IP:n selvittämiseen.
 *
 * 2. **Lukeminen (HTTP).** Testo Smart pyörittää HTTP-palvelinta portissa
 *    `54000`. `GET /api/data/live` palauttaa kaikkien kytkettyjen
 *    antureiden reaaliaikaiset arvot JSON-muodossa.
 *
 * ## Tärkeä rajoite
 *
 * Rajapinta on käytettävissä vain, kun Testo Smart on **etualanalla**
 * (foreground). Tällöin myös Testo Smart itse yhdistää anturit
 * Bluetoothilla, joten oma sovellus ei tarvitse BLE-yhteyksiä lainkaan.
 *
 * Lisäksi: discovery-broadcastia ei lähetetä mittauksen ollessa käynnissä,
 * mutta HTTP-rajapinta pysyy käytettävissä. Siksi tallennamme viimeisimmän
 * löydetyn IP-osoitteen ja käytämme sitä fallbackina.
 */
class TestoHttpClient(private val context: Context) {

    sealed interface State {
        data object Idle : State

        /** Etsitään Testo Smart -sovellusta verkkosta. */
        data object Discovering : State

        /** Testo Smart löytyi ja data luetaan. */
        data class Streaming(
            val host: String,
            val data: TestoLiveParser.LiveData,
        ) : State

        /** Yhteys ei onnistunut tai on katkennut. */
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val http = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()

    /** Viimeisin löydetty Testo Smart -palvelimen osoite. */
    @Volatile
    private var lastKnownHost: String? = null

    private var discoveryJob: kotlinx.coroutines.Job? = null
    private var pollJob: kotlinx.coroutines.Job? = null

    /** Onko Testo Smart -palvelin löytynyt. */
    val isConnected: Boolean get() = _state.value is State.Streaming

    /**
     * Käynnistää etsimisen ja lukemisen.
     *
     * @param scope coroutine scope, jossa taustatyö pyörii
     * @param pollIntervalMs lukutiheys millisekunteina
     */
    fun start(scope: CoroutineScope, pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS) {
        stop()
        _state.value = State.Discovering

        discoveryJob = scope.launch(Dispatchers.IO) {
            listenForDiscovery()
        }
        pollJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val host = lastKnownHost ?: LOCALHOST
                val result = fetchLive(host)
                if (result != null) {
                    lastKnownHost = host
                    _state.value = State.Streaming(host, result)
                } else {
                    // Yhteys katkesi: yritä ensin paikallista osoitetta.
                    val fallback = if (host != LOCALHOST) fetchLive(LOCALHOST) else null
                    if (fallback != null) {
                        lastKnownHost = LOCALHOST
                        _state.value = State.Streaming(LOCALHOST, fallback)
                    } else {
                        _state.value = State.Failed("Testo Smart -sovellukseen ei saada yhteyttä")
                    }
                }
                delay(pollIntervalMs)
            }
        }
    }

    /** Lopettaa etsimisen ja lukemisen. */
    fun stop() {
        discoveryJob?.cancel()
        pollJob?.cancel()
        discoveryJob = null
        pollJob = null
        _state.value = State.Idle
    }

    /**
     * Lukee live-datan annetusta osoitteesta.
     *
     * @return data tai null, jos yhteys tai jäsennys epäonnistui
     */
    suspend fun fetchLive(host: String): TestoLiveParser.LiveData? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("http://$host:$HTTP_PORT/api/data/live")
                .header("Accept", "application/json")
                .build()

            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.string() ?: return@runCatching null
                val parsed = TestoLiveParser.parse(body)
                if (parsed.probes.isEmpty()) null else parsed
            }
        }.getOrNull()
    }

    /**
     * Kuuntelee Testo Smart -sovelluksen discovery-broadcastia.
     *
     * Broadcast tulee osoitteeseen 255.255.255.255:53955 kerran sekunnissa
     * jokaisella verkolla, johon sovellus on yhteydessä.
     */
    private suspend fun listenForDiscovery() {
        // Android vaatii multicast-lukon, jotta saa broadcast-viestit.
        val multicastLock = acquireMulticastLock()

        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = DISCOVERY_SOCKET_TIMEOUT_MS
                val buffer = ByteArray(1024)
                val packet = DatagramPacket(buffer, buffer.size)

                while (currentScopeActive()) {
                    try {
                        socket.receive(packet)
                        val json = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val host = extractHost(json)
                        if (host != null && host != lastKnownHost) {
                            lastKnownHost = host
                        }
                    } catch (e: java.net.SocketTimeoutException) {
                        // Ei viestejä tällä hetkellä - jatka kuuntelua.
                    } catch (e: Exception) {
                        // Verkkovirhe: yritä uudelleen seuraavalla kierroksella.
                    }
                }
            }
        } finally {
            multicastLock?.release()
        }
    }

    /** Purkaa hostin discovery-viestistä. */
    private fun extractHost(json: String): String? {
        val marker = "\"HttpServerIPv4\""
        val start = json.indexOf(marker)
        if (start < 0) return null
        val colon = json.indexOf(':', start + marker.length)
        if (colon < 0) return null
        val quoteStart = json.indexOf('"', colon)
        if (quoteStart < 0) return null
        val quoteEnd = json.indexOf('"', quoteStart + 1)
        if (quoteEnd < 0) return null
        val host = json.substring(quoteStart + 1, quoteEnd)
        return host.ifBlank { null }
    }

    /** Ottaa multicast-lukon (Android estää broadcastit ilman sitä). */
    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        val wifiManager = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            wifiManager.createMulticastLock("testo-discovery")
        } else {
            @Suppress("DEPRECATION")
            wifiManager.createMulticastLock("testo-discovery")
        }.apply {
            setReferenceCounted(true)
            acquire()
        }
    }

    /** Onko taustatyö vielä käynnissä (discovery-silmukka). */
    private fun currentScopeActive(): Boolean =
        discoveryJob?.isActive ?: false

    companion object {
        /** Testo Smart -sovelluksen HTTP-portti. */
        const val HTTP_PORT = 54000

        /** Testo Smart -sovelluksen discovery-portti. */
        const val DISCOVERY_PORT = 53955

        /** Oletuslukutiheys. */
        const val DEFAULT_POLL_INTERVAL_MS = 1000L

        /** Discovery-paketin odotusaika. */
        private const val DISCOVERY_SOCKET_TIMEOUT_MS = 2000

        /**
         * Paikallinen osoite.
         *
         * Testo Smart pyörii samalla tabletilla kuin oma sovellus, joten
         * palvelin on tavoitettavissa myös localhostilla.
         */
        const val LOCALHOST = "127.0.0.1"
    }
}
