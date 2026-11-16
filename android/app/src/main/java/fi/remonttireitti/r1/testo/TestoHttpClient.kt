package fi.remonttireitti.r1.testo

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Testo Smart -sovelluksen datapolku **toiselta laitteelta**.
 *
 * ## Arkitehtuuri
 *
 * Testo Smart -sovellus itse yhdistää Testo Smart Probe -anturit
 * Bluetoothilla ja **jakaa** saadut arvot lähiverkossa. Tämä luokka lukee
 * ne verkon yli - se ei tarvitse Bluetoothia lainkaan.
 *
 * ```
 *  iPhone 16                    tablet (R1 Mittari)
 *  ┌──────────────────┐         ┌────────────────────────┐
 *  │ Testo Smart app  │         │ TestoHttpClient        │
 *  │  ├ BLE → anturit │         │  ├ discovery :53955    │
 *  │  ├ HTTP :54000   │◄────────┤  ├ live-bcast :53957   │
 *  │  └ UDP-bcast     │────────►│  └ HTTP-poll :54000    │
 *  └──────────────────┘  WiFi   └────────────────────────┘
 * ```
 *
 * ## Kolme kanavaa
 *
 * 1. **Discovery (UDP :53955)** - Testo Smart lähettää kerran sekunnissa
 *    broadcastin, jossa on sovelluksen IP-osoite. Tällä tabletti löytää
 *    iPhonen automaattisesti.
 *
 * 2. **Live values -broadcast (UDP :53957, beta)** - Testo Smart lähettää
 *    reaaliaikaiset arvot push-muodossa **myös mittauksen ollessa käynnissä**.
 *    Vaatii Testo Smart -sovelluksessa asetuksen
 *    *Asetukset → Lisäasetukset → Test beta features → Live values UDP broadcast*
 *    (sovellus käynnistettävä uudelleen).
 *
 * 3. **HTTP (TCP :54000)** - `GET /api/data/live` palauttaa arvot JSONina.
 *    Toimii myös mittauksen aikana, mutta vaatii tunnetun IP-osoitteen.
 *
 * ## Tärkeä rajoite
 *
 * Testo Smart **ei lähetä discovery-broadcastia mittauksen ollessa käynnissä**.
 * Siksi tabletti tallentaa viimeisimmän löydetyn IP-osoitteen pysyvästi
 * ja käyttää sitä fallbackina. Sama koskee sovelluksen uudelleenkäynnistystä:
 * tallennettu osoite pelastaa tilanteen, jossa mittaus on jo käynnissä.
 *
 * Rajapinta on virallinen ja dokumentoitu:
 * https://developers.testo.dev/smart/device-to-device/
 */
class TestoHttpClient(
    private val context: Context,
    /** Kutsutaan kun löydetään uusi Testo Smart -palvelimen osoite. */
    private val onHostDiscovered: (String) -> Unit = {},
) {

    sealed interface State {
        data object Idle : State

        /** Etsitään Testo Smart -sovellusta verkkosta. */
        data object Discovering : State

        /** Testo Smart löytyi ja data luetaan. */
        data class Streaming(
            val host: String,
            val data: TestoLiveParser.LiveData,
            val transport: Transport,
        ) : State

        /** Yhteys ei onnistunut tai on katkennut. */
        data class Failed(val message: String) : State
    }

    /** Mistä kanavasta data tuli. */
    enum class Transport(val label: String) {
        /** HTTP-poll Testo Smart -palvelimelta (:54000). */
        Http("HTTP :54000"),

        /** Push-broadcast lähiverkkossa (:53957). */
        Broadcast("UDP-broadcast :53957"),
    }

    /** Miten nykyinen palvelimen osoite on saatu. */
    enum class HostSource(val label: String) {
        /** Käyttäjä on syöttänyt IP-osoitteen käsin. */
        Manual("Käsin annettu IP"),

        /** Löydetty discovery-broadcastista. */
        Auto("Löydetty lähiverkosta"),

        /** Testo Smart pyörii tällä laitteella itsessään. */
        Local("Tämä laite"),
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Lähiverkosta löydetyt Testo Smart -sovellukset.
     *
     * Yksi sovellus tarkoittaa yksiselitteistä yhteyttä. Jos lähiverkossa on
     * kaksi Testo Smart -sovellusta, mitään ei valita automaattisesti:
     * käyttäjä valitsee oikean listasta, jotta mittaus ei peri väärän
     * laitteen arvoja.
     */
    private val _candidates = MutableStateFlow<List<TestoCandidate>>(emptyList())
    val candidates: StateFlow<List<TestoCandidate>> = _candidates.asStateFlow()

    /** Käsin annettu osoite (jos sellainen on asetettu). */
    @Volatile
    private var manualHost: String? = null

    /** Viimeisin löydetty osoite (discovery- tai broadcastista). */
    @Volatile
    private var discoveredHost: String? = null

    /** Viimeisin broadcastilla saatu data. */
    @Volatile
    private var broadcastData: BroadcastData? = null

    /** Oma WLAN-IP ja sen haettuaika. */
    @Volatile
    private var cachedOwnIp: String? = null

    @Volatile
    private var cachedOwnIpAt: Long = 0L

    private var discoveryJob: Job? = null
    private var broadcastJob: Job? = null
    private var pollJob: Job? = null
    private var scanJob: Job? = null

    /** Broadcastilla saatu data ja sen ajankohta. */
    private data class BroadcastData(
        val host: String,
        val data: TestoLiveParser.LiveData,
        val at: Long,
    )

    /** Onko Testo Smart -palvelin löytynyt. */
    val isConnected: Boolean get() = _state.value is State.Streaming

    /** Nykyisen yhteyden lähde. */
    val hostSource: HostSource
        get() = when {
            manualHost != null -> HostSource.Manual
            discoveredHost != null -> HostSource.Auto
            else -> HostSource.Local
        }

    /** Palvelimen osoite, jota tällä hetkellä käytetään. */
    val resolvedHost: String?
        get() = manualHost ?: discoveredHost

    /**
     * Asettaa käsin annetun IP-osoitteen.
     *
     * Tyhjä arvo palauttaa automaattiseen hakuun.
     */
    fun setManualHost(host: String?) {
        val cleaned = host?.trim()?.takeIf { it.isNotEmpty() }
        manualHost = cleaned
    }

    /**
     * Asettaa tallennetun (aiemmin löydetyn) osoitteen käyttöön.
     *
     * Kutsutaan käynnistyksessä, jotta mittaus voidaan jatkaa vaikka
     * discovery-broadcastia ei lähetettäisi.
     */
    fun setRestoredHost(host: String?) {
        val cleaned = host?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned != null && discoveredHost == null) discoveredHost = cleaned
    }

    /**
     * Käynnistää etsimisen ja lukemisen.
     *
     * @param scope coroutine scope, jossa taustatyö pyörii
     * @param pollIntervalMs lukutiheys millisekunteina
     */
    fun start(scope: CoroutineScope, pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS) {
        stop()
        _state.value = State.Discovering

        discoveryJob = scope.launch(Dispatchers.IO) { listenForDiscovery() }
        broadcastJob = scope.launch(Dispatchers.IO) { listenForLiveBroadcast() }
        pollJob = scope.launch(Dispatchers.IO) { pollLoop(pollIntervalMs) }
        scanJob = scope.launch(Dispatchers.IO) { scanLoop() }
    }

    /** Lopettaa etsimisen ja lukemisen. */
    fun stop() {
        discoveryJob?.cancel()
        broadcastJob?.cancel()
        pollJob?.cancel()
        scanJob?.cancel()
        discoveryJob = null
        broadcastJob = null
        pollJob = null
        scanJob = null
        _state.value = State.Idle
    }

    /**
     * Lukee live-datan annetusta osoitteesta.
     *
     * @return data tai null, jos yhteys tai jäsennys epäonnistui
     */
    suspend fun fetchLive(host: String): TestoLiveParser.LiveData? = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet("http://$host:$HTTP_PORT/api/data/live") ?: return@runCatching null
            val parsed = TestoLiveParser.parse(body)
            if (parsed.probes.isEmpty()) null else parsed
        }.getOrNull()
    }

    /**
     * Lukee URL:n sisällön HTTP-syyn avulla.
     *
     * Käytetään HttpURLConnectionia OkHttpin sijaan, jotta sama koodi toimii
     * myös Android 4.4 -laitteilla (OkHttp vaatii API 21).
     */
    private fun httpGet(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = HTTP_TIMEOUT_MS
                readTimeout = HTTP_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    // -------------------------------------------------------------- silmukat

    /**
     * Pollaa HTTP-rajapintaa osoitteeseen, joka on käytössä.
     *
     * Osoitteet kokeillaan tässä järjestyksessä:
     *  1. käsin annettu IP
     *  2. viimeisin löydetty IP (discovery / broadcast)
     *  3. `127.0.0.1` - Testo Smart samalla laitteella
     *  4. oma WLAN-IP - Testo Smart samalla laitteella, mutta palvelin on
     *     sidottu vain verkkoliitäntään (ei loopbackiin)
     */
    private suspend fun pollLoop(pollIntervalMs: Long) {
        while (pollJob?.isActive == true) {
            val hosts = candidateHosts()
            var connected = false

            for (host in hosts) {
                val result = fetchLive(host)
                if (result != null) {
                    publish(host, result, Transport.Http)
                    connected = true
                    break
                }
            }

            if (!connected) publishFailure(hosts)
            delay(pollIntervalMs)
        }
    }

    /** Osoitteet, joita kokeillaan vuorotellen. */
    private suspend fun candidateHosts(): List<String> {
        val hosts = LinkedHashSet<String>()
        manualHost?.let { hosts.add(it) }
        discoveredHost?.let { hosts.add(it) }
        hosts.add(LOCALHOST)
        ownIp()?.let { hosts.add(it) }
        return hosts.toList()
    }

    /**
     * Kuuntelee Testo Smart -sovelluksen discovery-broadcastia (:53955).
     *
     * Testo Smart lähettää broadcastin kerran sekunnissa jokaisella
     * verkolla, johon se on yhteydessä. Broadcastia ei lähetetä mittauksen
     * ollessa käynnissä.
     */
    private suspend fun listenForDiscovery() {
        val multicastLock = acquireMulticastLock()

        try {
            val socket = openBroadcastSocket(DISCOVERY_PORT) ?: return
            socket.use {
                val buffer = ByteArray(2048)
                while (discoveryJob?.isActive == true) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val info = TestoDiscovery.parse(raw) ?: continue
                        if (info.host != discoveredHost) {
                            discoveredHost = info.host
                            onHostDiscovered(info.host)
                        }
                    } catch (e: SocketTimeoutException) {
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

    /**
     * Kuuntelee Testo Smart -sovelluksen live values -broadcastia (:53957).
     *
     * Tämä on Teston beta-ominaisuus, joka lähettää arvot **myös mittauksen
     * aikana** - siinä missä discovery-broadcasti hiljenee. Viestin muoto on
     * sama kuin `GET /api/data/live`.
     */
    private suspend fun listenForLiveBroadcast() {
        val multicastLock = acquireMulticastLock()

        try {
            val socket = openBroadcastSocket(LIVE_BROADCAST_PORT) ?: return
            socket.use {
                val buffer = ByteArray(8192)
                while (broadcastJob?.isActive == true) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val parsed = TestoLiveParser.parse(raw)
                        if (parsed.probes.isEmpty()) continue

                        // Lähettäjän IP-osoite on Testo Smart -sovelluksen osoite.
                        val host = packet.address?.hostAddress ?: continue
                        broadcastData = BroadcastData(host, parsed, System.currentTimeMillis())
                        if (host != discoveredHost) {
                            discoveredHost = host
                            onHostDiscovered(host)
                        }
                        publish(host, parsed, Transport.Broadcast)
                    } catch (e: SocketTimeoutException) {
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

    // ------------------------------------------------------------ apurit

    /**
     * Etsii Testo Smart -palvelinta lähiverkosta.
     *
     * Käytetään varavaihtoehtona, jos discovery-broadcast ei tule perille
     * (broadcastit ovat usein estettyjä wLAN-ympäristöissä).
     *
     * Jos lähiverkossa on **useita** Testo Smart -sovelluksia, mitään ei
     * valita automaattisesti: käyttäjä valitsee oikean listasta. Muuten
     * tabletti voisi mitata väärän laitteen antureita.
     */
    private suspend fun scanLoop() {
        while (scanJob?.isActive == true) {
            delay(SCAN_START_DELAY_MS)
            if (discoveredHost != null) continue

            val local = localIpv4() ?: continue
            val found = scanNetwork(local)
            if (found.size == 1) {
                val host = found.first().host
                if (host != discoveredHost && !isLocalConnection()) {
                    discoveredHost = host
                    onHostDiscovered(host)
                }
            }
            delay(SCAN_REPEAT_DELAY_MS)
        }
    }

    /**
     * Skannaa lähiverkon ja julkaisee löydetyt Testo Smart -sovellukset.
     *
     * @return löydetyt sovellukset
     */
    suspend fun scan(): List<TestoCandidate> {
        val local = localIpv4() ?: return emptyList()
        val found = scanNetwork(local)
        if (found.size == 1) {
            val host = found.first().host
            if (host != discoveredHost && !isLocalConnection()) {
                discoveredHost = host
                onHostDiscovered(host)
            }
        }
        return found
    }

    /**
     * Onko yhteys omaan laitteeseen (loopback tai oma WLAN-IP).
     *
     * Oma Testo Smart on aina etusijalla: lähiverkosta löytynyt toinen
     * Testo Smart -sovellus ei saa kaapata yhteyttä sieltä, vaan käyttäjä
     * valitsee sen itse listasta.
     */
    private fun isLocalConnection(): Boolean {
        val current = _state.value
        if (current !is State.Streaming) return false
        return current.host == LOCALHOST || current.host == cachedOwnIp
    }

    /**
     * Tekee lähiverkon skannauksen ja päivittää ehdokaslistan.
     */
    private suspend fun scanNetwork(localIp: String): List<TestoCandidate> {
        val found = TestoNetworkScanner.findAll(localIp)
        _candidates.value = found
        return found
    }

    /** Tabletin oma IPv4-osoite lähiverkossa. */
    private suspend fun localIpv4(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager ?: return@runCatching null
            val network = manager.activeNetwork ?: return@runCatching null
            val properties = manager.getLinkProperties(network) ?: return@runCatching null
            properties.linkAddresses
                .mapNotNull { it.address as? Inet4Address }
                .firstOrNull { !it.isLinkLocalAddress }
                ?.hostAddress
        }.getOrNull()
    }

    /**
     * Avaa UDP-socketin broadcast-porttiin.
     *
     * @return socket tai null, jos porttiin ei voitu sitoutua
     */
    private fun openBroadcastSocket(port: Int): DatagramSocket? = runCatching {
        DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            soTimeout = BROADCAST_SOCKET_TIMEOUT_MS
            bind(InetSocketAddress(port))
        }
    }.getOrNull()

    /**
     * Julkaisee datan tilana.
     *
     * Tuore broadcast-data on etusijalla, koska se toimii myös mittauksen
     * aikana, jolloin discovery-broadcast hiljenee.
     */
    private fun publish(
        host: String,
        data: TestoLiveParser.LiveData,
        transport: Transport,
    ) {
        val fresh = freshBroadcast()
        if (fresh != null && transport == Transport.Http) {
            _state.value = State.Streaming(fresh.host, fresh.data, Transport.Broadcast)
        } else {
            _state.value = State.Streaming(host, data, transport)
        }
    }

    /** Julkaisee virhetilan, jos broadcast-data ei ole tuoretta. */
    private fun publishFailure(hosts: List<String>) {
        val fresh = freshBroadcast()
        if (fresh != null) {
            _state.value = State.Streaming(fresh.host, fresh.data, Transport.Broadcast)
        } else {
            _state.value = State.Failed(
                if (manualHost != null) {
                    "Testo Smart -palvelimeen (${manualHost}) ei saada yhteyttä"
                } else {
                    "Testo Smart -sovellusta ei löydy (kokeiltu: ${hosts.joinToString(", ")})"
                },
            )
        }
    }

    /**
     * Tabletin oma WLAN-IP-osoite.
     *
     * Testo Smart saattaa sitoa HTTP-palvelimensa vain verkkoliitäntään,
     * jolloin `127.0.0.1` ei tavoita sitä - mutta oma IP-osoite tavoittaa.
     */
    private suspend fun ownIp(): String? {
        val now = System.currentTimeMillis()
        val cached = cachedOwnIp
        if (cached != null && now - cachedOwnIpAt < OWN_IP_CACHE_MS) return cached

        val ip = localIpv4()
        if (ip != null) {
            cachedOwnIp = ip
            cachedOwnIpAt = now
        }
        return ip
    }

    /** Palauttaa broadcast-datan, jos se on vielä tuoretta. */
    private fun freshBroadcast(): BroadcastData? {
        val data = broadcastData ?: return null
        val age = System.currentTimeMillis() - data.at
        return if (age <= BROADCAST_FRESHNESS_MS) data else null
    }

    /** Ottaa multicast-lukon (Android estää broadcastit ilman sitä). */
    private fun acquireMulticastLock(): WifiManager.MulticastLock? {
        val wifiManager = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val lock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            wifiManager.createMulticastLock("testo-discovery")
        } else {
            @Suppress("DEPRECATION")
            wifiManager.createMulticastLock("testo-discovery")
        }
        lock.setReferenceCounted(true)
        // Lukon hankinta epäonnistuu joillakin laitteilla ilman
        // CHANGE_WIFI_MULTICAST_STATE-lupaa. Discovery ei toimi silloin,
        // mutta sovellus ei saa kaatua: anturit voidaan silti osoittaa
        // käsin Testo Smartin osoitteella.
        return try {
            lock.acquire()
            lock
        } catch (e: SecurityException) {
            null
        }
    }

    companion object {
        /** Testo Smart -sovelluksen HTTP-portti. */
        const val HTTP_PORT = 54000

        /** Testo Smart -sovelluksen discovery-portti. */
        const val DISCOVERY_PORT = 53955

        /** Testo Smart -sovelluksen live values -broadcast-portti (beta). */
        const val LIVE_BROADCAST_PORT = 53957

        /** Oletuslukutiheys. */
        const val DEFAULT_POLL_INTERVAL_MS = 1000L

        /** HTTP-pyynnön aikakatkaisu (ms). */
        private const val HTTP_TIMEOUT_MS = 3000

        /** Broadcast-paketin odotusaika. */
        private const val BROADCAST_SOCKET_TIMEOUT_MS = 2000

        /** Kuinka vanha broadcast-data kelpataanan tuoreeksi. */
        private const val BROADCAST_FRESHNESS_MS = 5000L

        /** Kuinka kauan odotetaan discovery-broadcastia ennen skannausta. */
        private const val SCAN_START_DELAY_MS = 8000L

        /** Kuinka usein skannataan, jos palvelinta ei ole löytynyt. */
        private const val SCAN_REPEAT_DELAY_MS = 30_000L

        /** Kuinka kauan oma IP-osoite pidetään välimuistissa. */
        private const val OWN_IP_CACHE_MS = 30_000L

        /**
         * Paikallinen osoite.
         *
         * Käytetään, jos Testo Smart pyörii samalla laitteella kuin oma
         * sovellus. iPhone-asetuksessa osoite tulee discovery-broadcastista.
         */
        const val LOCALHOST = "127.0.0.1"
    }
}
