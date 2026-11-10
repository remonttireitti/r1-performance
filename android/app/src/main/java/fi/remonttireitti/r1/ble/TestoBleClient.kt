package fi.remonttireitti.r1.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Anturin rooli R1-mittauksessa.
 *
 * Mittaukseen tarvitaan samanaikaisesti useita Testo-antureita:
 * kaksi painemittaria (matala ja korkea paine) ja kolme
 * lämpötilamittaria. Jokainen yhteys määritellään roolilleen.
 */
enum class ProbeRole(
    val label: String,
    val expectsPressure: Boolean,
) {
    Unassigned("Määritettävä", false),
    LowPressure("Matalapaine", true),
    HighPressure("Korkeapaine", true),
    SuctionTemperature("Imukaasun lämpötila", false),
    DischargeTemperature("Kuumakaasun lämpötila", false),
    LiquidTemperature("Nestelinjan lämpötila", false),
    ;

    companion object {
        /** Roolit, jotka odottavat painemittaria. */
        val pressureRoles: List<ProbeRole> get() = entries.filter { it.expectsPressure }

        /** Roolit, jotka odottavat lämpötilamittaria. */
        val temperatureRoles: List<ProbeRole> get() = entries.filter { !it.expectsPressure && it != Unassigned }
    }
}

/** Yhden anturin mittausarvot. */
data class ProbeReading(
    val address: String,
    val role: ProbeRole,
    val values: Map<String, Float>,
    val lastFrameHex: String,
) {
    /** Paine baareina (gauge), jos anturi on painemittari. */
    val pressureBarG: Double?
        get() = values["pressure_pa"]?.let { it / 100_000.0 }

    /** Lämpötila celsiuksena, jos anturi on lämpötilamittari. */
    val temperatureC: Double?
        get() = values["temperature_c"]?.toDouble()

    val batteryPct: Double? get() = values["battery_pct"]?.toDouble()
}

/** Löydetty Testo-anturi skannauksessa. */
data class DiscoveredProbe(
    val address: String,
    val name: String?,
    val rssi: Int,
) {
    val displayName: String get() = name?.takeIf { it.isNotBlank() } ?: address
}

/**
 * Testo Smart Probe -anturien BLE-asiakas.
 *
 * Testo ei tarjoa Testo Smart Appin ulkopuolista rajapintaa, joten sovellus
 * puhuu antureille suoraan avoimella BLE-protokollalla:
 *
 *   palvelu FFF0, kirjoitus FFF1 (käynnistys), ilmoitus FFF2 (mittausarvot).
 *
 * Anturiin lähetetään kolme käynnistyskomentoa, jonka jälkeen laite lähettää
 * mittausarvot ilmoitusviesteinä. Viestissä on sanamerkki (esim.
 * "DifferentialPressure") ja heti sen jälkeen 4 tavua IEEE-754 LE -liukuluku.
 *
 * Useita antureita voidaan käyttää samanaikaisesti: jokaisella yhteydellä on
 * oma GATT-yhteys ja rooli.
 */
class TestoBleClient(private val context: Context) {

    sealed interface State {
        data object Idle : State
        data class Scanning(val probes: List<DiscoveredProbe>) : State
        data class Connecting(val address: String) : State
        data class Streaming(val readings: List<ProbeReading>) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val adapter = ContextCompat.getSystemService(context, android.bluetooth.BluetoothManager::class.java)?.adapter

    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null

    /** Aktiiviset yhteydet: MAC-osoite -> (GATT, rooli). */
    private val connections = ConcurrentHashMap<String, Connection>()

    private val discovered = linkedMapOf<String, DiscoveredProbe>()

    private class Connection(
        val address: String,
        val gatt: BluetoothGatt,
        var role: ProbeRole,
        var values: Map<String, Float> = emptyMap(),
        var lastFrameHex: String = "",
    )

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            val name = result.scanRecord?.deviceName ?: safeName(device)
            if (name == null && !looksLikeTesto(result)) return
            discovered[device.address] = DiscoveredProbe(device.address, name, result.rssi)
            publishScanning()
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = State.Failed("Skannaus epäonnistui (virhekoodi $errorCode)")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val address = g.device?.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                @Suppress("DEPRECATION")
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                connections.remove(address)
                publishReadings()
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val address = g.device?.address ?: return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.value = State.Failed("Palvelujen haku epäonnistui")
                return
            }
            val service = g.getService(UUID.fromString(TestoProtocol.SERVICE_UUID))
            if (service == null) {
                _state.value = State.Failed("Anturista ei löytynyt Testo-palvelua (FFF0)")
                return
            }
            val write = service.getCharacteristic(UUID.fromString(TestoProtocol.WRITE_UUID))
            val notify = service.getCharacteristic(UUID.fromString(TestoProtocol.NOTIFY_UUID))
            if (write == null || notify == null) {
                _state.value = State.Failed("Anturin FFF1/FFF2-ominaisuudet puuttuvat")
                return
            }

            g.setCharacteristicNotification(notify, true)
            val descriptor = notify.getDescriptor(UUID.fromString(CCC_DESCRIPTOR_UUID))
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                }
            }
            sendEnableCommands(g, write)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            handleFrame(g, value)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            handleFrame(g, characteristic.value ?: return)
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendEnableCommands(g: BluetoothGatt, write: BluetoothGattCharacteristic) {
        // Komentojen lähetys on peräkkäistä, joten ne lähetetään
        // erillisessä säikeessä. GATT-operaatiot eivät salli rinnakkaisia
        // kirjoituksia samaan yhteyteen.
        Thread {
            for (hex in TestoProtocol.ENABLE_COMMANDS) {
                val bytes = hex.hexToBytes()
                val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    g.writeCharacteristic(write, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                        BluetoothGatt.GATT_SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    run { write.value = bytes; g.writeCharacteristic(write) }
                }
                if (!ok) {
                    _state.value = State.Failed("Anturille ei voitu lähettää käynnistyskomentoa")
                    return@Thread
                }
                // Komentojen väliin tarvitaan tauko, muuten laite jättää osan
                // komennoista vastaamatta.
                Thread.sleep(150)
            }
        }.start()
    }

    private fun handleFrame(g: BluetoothGatt, value: ByteArray) {
        val address = g.device?.address ?: return
        val parsed = TestoProtocol.parseAll(value)
        if (parsed.isEmpty()) return
        val connection = connections[address] ?: return
        connection.values = parsed
        connection.lastFrameHex = TestoProtocol.toHex(value)
        publishReadings()
    }

    @SuppressLint("MissingPermission")
    fun startScanning() {
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null) {
            _state.value = State.Failed("Laitteessa ei ole Bluetooth-adapteria")
            return
        }
        if (!hasBluetoothPermission()) {
            _state.value = State.Failed("Bluetooth-lupa puuttuu")
            return
        }
        if (!bluetoothAdapter.isEnabled) {
            _state.value = State.Failed("Bluetooth ei ole päällä")
            return
        }
        discovered.clear()
        val leScanner = bluetoothAdapter.bluetoothLeScanner
        if (leScanner == null) {
            _state.value = State.Failed("BLE-skannaus ei ole käytettävissä")
            return
        }
        scanner = leScanner
        val filters = listOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(UUID.fromString(TestoProtocol.SERVICE_UUID))).build(),
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        leScanner.startScan(filters, settings, scanCallback)
        publishScanning()
    }

    @SuppressLint("MissingPermission")
    fun stopScanning() {
        scanner?.stopScan(scanCallback)
        scanner = null
    }

    /**
     * Yhdistä anturiin ja anna sille rooli.
     *
     * @param address anturin MAC-osoite
     * @param role anturin rooli mittauksessa
     */
    @SuppressLint("MissingPermission")
    fun connect(address: String, role: ProbeRole = ProbeRole.Unassigned) {
        if (!hasBluetoothPermission()) {
            _state.value = State.Failed("Bluetooth-lupa puuttuu")
            return
        }
        val bluetoothAdapter = adapter ?: run {
            _state.value = State.Failed("Bluetooth-adapteri puuttuu")
            return
        }
        _state.value = State.Connecting(address)
        val device: BluetoothDevice = runCatching { bluetoothAdapter.getRemoteDevice(address) }.getOrNull()
            ?: run { _state.value = State.Failed("Anturia ei löytynyt"); return }
        connections[address]?.gatt?.close()
        val gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        connections[address] = Connection(address, gatt, role)
    }

    /** Vaihda anturin roolia mittauksessa. */
    fun setRole(address: String, role: ProbeRole) {
        connections[address]?.role = role
        publishReadings()
    }

    @SuppressLint("MissingPermission")
    fun disconnect(address: String) {
        connections.remove(address)?.let { connection ->
            connection.gatt.disconnect()
            connection.gatt.close()
        }
        publishReadings()
    }

    fun disconnectAll() {
        connections.values.forEach { connection ->
            connection.gatt.disconnect()
            connection.gatt.close()
        }
        connections.clear()
        publishReadings()
    }

    /** Nykyiset lukemat roolien mukaan. */
    fun readings(): List<ProbeReading> = connections.values.map {
        ProbeReading(it.address, it.role, it.values, it.lastFrameHex)
    }

    private fun publishScanning() {
        _state.value = State.Scanning(discovered.values.toList())
    }

    private fun publishReadings() {
        val active = connections.values.filter { it.values.isNotEmpty() }
        if (active.isEmpty()) {
            _state.value = State.Idle
            return
        }
        _state.value = State.Streaming(
            active.map {
                ProbeReading(it.address, it.role, it.values, it.lastFrameHex)
            },
        )
    }

    private fun hasBluetoothPermission(): Boolean {
        val scan = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.BLUETOOTH_SCAN,
        ) == PackageManager.PERMISSION_GRANTED
        val connect = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
        return scan && connect
    }

    @SuppressLint("MissingPermission")
    private fun safeName(device: BluetoothDevice): String? =
        runCatching { device.name }.getOrNull()

    private fun looksLikeTesto(result: ScanResult): Boolean {
        val name = result.scanRecord?.deviceName?.lowercase() ?: return false
        return name.contains("testo") || name.contains("smart")
    }

    private fun String.hexToBytes(): ByteArray {
        val clean = filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    private companion object {
        const val CCC_DESCRIPTOR_UUID = "00002902-0000-1000-8000-00805f9b34fb"
    }
}
