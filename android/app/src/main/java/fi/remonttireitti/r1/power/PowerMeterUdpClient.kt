package fi.remonttireitti.r1.power

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import kotlinx.serialization.json.jsonObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * ESP32-mittasalkun sähkömittausdata UDP:lla.
 *
 * Mittasalkku (ESP32 + 3 x PZEM-004T v3.0) liittyy samaan WiFi-verkkoon
 * kuin tabletti ja lähettää mittausarvot UDP-datagrammeina.
 *
 * Viestin muoto ( sama kuin BLE-lähetyksessä):
 * ```json
 * {"p":12.34,"tp":12.34,"p1":4.1,"p2":4.1,"p3":4.1,
 *  "u1":231.0,"u2":229.5,"u3":230.8,
 *  "i1":18.2,"i2":17.9,"i3":18.4,
 *  "pf1":0.94,"pf2":0.93,"pf3":0.94,"e":145230}
 * ```
 *
 * Mittasalkku lähettää myös **broadcastina**, jolloin tabletti kuulee sen
 * ilman erillistä IP-osoitteen tallennusta. Tämä on käytännöllistä, koska
 * 4G-modeemin DHCP jakaa IP-osoitteet uudelleen yhteyden katkettua.
 */
class PowerMeterUdpClient {

    sealed interface State {
        data object Idle : State
        data object Listening : State
        data class Connected(val reading: ThreePhaseElectrical) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private var listenJob: Job? = null

    /** Onko mittausdataa saatu. */
    val hasData: Boolean get() = _state.value is State.Connected

    /**
     * Käynnistää kuuntelun.
     *
     * @param scope coroutine scope, jossa taustatyö pyörii
     * @param port UDP-portti, jolle mittasalkku lähettää
     */
    fun start(scope: CoroutineScope, port: Int = DEFAULT_PORT) {
        stop()
        _state.value = State.Listening

        listenJob = scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = SOCKET_TIMEOUT_MS
                    val buffer = ByteArray(1024)

                    while (isActive) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                            val json = String(packet.data, 0, packet.length, Charsets.UTF_8)
                            parse(json)?.let { reading ->
                                _state.value = State.Connected(reading)
                            }
                        } catch (e: java.net.SocketTimeoutException) {
                            // Ei viestejä - mittasalkku lähettää kerran sekunnissa,
                            // joten lyhyt timeout on normaali.
                        }
                    }
                }
            } catch (e: Exception) {
                _state.value = State.Failed(e.message ?: "UDP-kuuntelu epäonnistui")
            }
        }
    }

    /** Lopettaa kuuntelun. */
    fun stop() {
        listenJob?.cancel()
        listenJob = null
        _state.value = State.Idle
    }

    /**
     * Jäsentää mittasalkun JSON-viestin.
     *
     * @return lukema, tai null jos viesti ei ollut kelvollinen
     */
    fun parse(json: String): ThreePhaseElectrical? = runCatching {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(json)
            .jsonObject
        fun num(key: String): Double =
            (obj[key] as? kotlinx.serialization.json.JsonPrimitive)
                ?.content?.toDoubleOrNull() ?: 0.0

        val p = num("p")
        // "tp" on kokonaispätöteho; jos se puuttuu, käytetään "p".
        val total = if (obj.containsKey("tp")) num("tp") else p
        ThreePhaseElectrical(
            powerKw = total,
            totalPowerKw = total,
            powerL1Kw = num("p1"),
            powerL2Kw = num("p2"),
            powerL3Kw = num("p3"),
            voltageL1 = num("u1"),
            voltageL2 = num("u2"),
            voltageL3 = num("u3"),
            currentL1 = num("i1"),
            currentL2 = num("i2"),
            currentL3 = num("i3"),
            powerFactorL1 = num("pf1"),
            powerFactorL2 = num("pf2"),
            powerFactorL3 = num("pf3"),
            energyWh = num("e"),
        )
    }.getOrNull()

    /**
     * Lähettää testiviestin osoitteeseen (ei tarvilla tuotannossa).
     *
     * Hyödyllinen testatessa, että tabletti kuulee mittasalkan.
     */
    suspend fun sendTest(targetIp: String, port: Int = DEFAULT_PORT) {
        withContext(Dispatchers.IO) {
            runCatching {
                DatagramSocket().use { socket ->
                    val payload = """{"p":1.234,"tp":1.234,"p1":1.234,"p2":0.0,"p3":0.0,"u1":230.0,"u2":0.0,"u3":0.0,"i1":5.4,"i2":0.0,"i3":0.0,"pf1":1.0,"pf2":0.0,"pf3":0.0,"e":0}"""
                    socket.send(
                        DatagramPacket(
                            payload.toByteArray(Charsets.UTF_8),
                            payload.length,
                            InetAddress.getByName(targetIp),
                            port,
                        ),
                    )
                }
            }
        }
    }

    companion object {
        /** Oletus-UDP-portti. */
        const val DEFAULT_PORT = 47811

        /** Socket-aikakatkais. */
        private const val SOCKET_TIMEOUT_MS = 3000
    }
}
