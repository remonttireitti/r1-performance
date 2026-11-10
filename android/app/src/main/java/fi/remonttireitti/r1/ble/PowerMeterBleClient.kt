package fi.remonttireitti.r1.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import java.util.UUID

/**
 * ESP32-mittasalkun BLE-asiakas.
 *
 * Mittasalkussa on ESP32 Mini ja kolme PZEM-004T v3.0 -moduulia
 * (Modbus-RTU-ketjuttuksena). ESP32 toimii BLE-lähettimenä ja lähettää
 * lasketun pätötehon, jännitteet ja teh扩容kertoimet tabletille.
 *
 * ESP32 palvelee omaa GATT-palveluaan; viesti on kompakti JSON-objekti
 * UTF-8-merkkeinä.
 */
class PowerMeterBleClient(private val context: Context) {

    sealed interface State {
        data object Idle : State
        data class Scanning(val devices: List<String>) : State
        data class Connecting(val address: String) : State
        data class Streaming(val address: String, val electrical: ThreePhaseElectrical) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val adapter = ContextCompat.getSystemService(context, android.bluetooth.BluetoothManager::class.java)?.adapter
    private var gatt: BluetoothGatt? = null
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private val found = linkedSetOf<String>()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: return
            if (!name.contains(PROBE_NAME_MARKER, ignoreCase = true)) return
            found.add(result.device.address)
            _state.value = State.Scanning(found.toList())
        }

        override fun onScanFailed(errorCode: Int) {
            _state.value = State.Failed("Skannaus epäonnistui (virhekoodi $errorCode)")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                @Suppress("DEPRECATION")
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                g.close()
                if (gatt === g) gatt = null
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.value = State.Failed("Palvelujen haku epäonnistui")
                return
            }
            val characteristic = g.getService(UUID.fromString(SERVICE_UUID))
                ?.getCharacteristic(UUID.fromString(CHARACTERISTIC_UUID))
            if (characteristic == null) {
                _state.value = State.Failed("Mittasalkun mittausominaisuutta ei löytynyt")
                return
            }
            g.setCharacteristicNotification(characteristic, true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(
                    characteristic.getDescriptor(UUID.fromString(CCC_DESCRIPTOR_UUID))!!,
                    android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                )
            } else {
                @Suppress("DEPRECATION")
                characteristic.getDescriptor(UUID.fromString(CCC_DESCRIPTOR_UUID))
                    ?.let { g.writeDescriptor(it, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) }
            }
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            parsePayload(String(value, Charsets.UTF_8))
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            parsePayload(String(characteristic.value ?: return, Charsets.UTF_8))
        }
    }

    private fun parsePayload(text: String) {
        val electrical = parseElectrical(text) ?: return
        val address = gatt?.device?.address ?: return
        _state.value = State.Streaming(address, electrical)
    }

    @SuppressLint("MissingPermission")
    fun startScanning() {
        val bluetoothAdapter = adapter
        if (bluetoothAdapter == null) {
            _state.value = State.Failed("Laitteessa ei ole Bluetooth-adapteria")
            return
        }
        if (!hasPermission()) {
            _state.value = State.Failed("Bluetooth-lupa puuttuu")
            return
        }
        found.clear()
        val leScanner = bluetoothAdapter.bluetoothLeScanner
        if (leScanner == null) {
            _state.value = State.Failed("BLE-skannaus ei ole käytettävissä")
            return
        }
        scanner = leScanner
        leScanner.startScan(null, android.bluetooth.le.ScanSettings.Builder()
            .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build(), scanCallback)
        _state.value = State.Scanning(emptyList())
    }

    fun stopScanning() {
        scanner?.stopScan(scanCallback)
        scanner = null
    }

    @SuppressLint("MissingPermission")
    fun connect(address: String) {
        if (!hasPermission()) {
            _state.value = State.Failed("Bluetooth-lupa puuttuu")
            return
        }
        _state.value = State.Connecting(address)
        val device: BluetoothDevice = adapter?.getRemoteDevice(address)
            ?: run { _state.value = State.Failed("Laitetta ei löytynyt"); return }
        gatt?.close()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_SCAN) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        /**
         * Mittasalkun oma GATT-palvelu.
         *
         * EI sama kuin Testo Smart Probe -antureiden FFF0, jotta skannaus
         * ei sekoitu mittasalkun ja lämpötila/paineantureiden välillä.
         */
        const val SERVICE_UUID = "0000ffe0-0000-1000-8000-00805f9b34fb"
        const val CHARACTERISTIC_UUID = "0000ffe1-0000-1000-8000-00805f9b34fb"
        const val CCC_DESCRIPTOR_UUID = "00002902-0000-1000-8000-00805f9b34fb"

        /** Mittasalkun BLE-nimen tunnusmerkki. */
        const val PROBE_NAME_MARKER = "R1-POWER"

        /**
         * Jäsentää ESP32:n lähettämän mittausviestin.
         *
         * Odotettu muoto:
         * {"p":12.34,"u1":231.0,"u2":229.5,"u3":230.8,"i1":18.2,"i2":17.9,"i3":18.4,
         *  "pf1":0.94,"pf2":0.93,"pf3":0.94,"tp":12.34,"e":145230}
         *
         * "e" on kertynyt energiamäärä watttitunteina.
         */
        fun parseElectrical(text: String): ThreePhaseElectrical? {
            val trimmed = text.trim()
            if (!trimmed.startsWith("{")) return null
            val values = mutableMapOf<String, Double>()
            for (part in trimmed.removePrefix("{").removeSuffix("}").split(',')) {
                val pieces = part.split(':')
                if (pieces.size != 2) continue
                val number = pieces[1].trim().toDoubleOrNull() ?: continue
                values[pieces[0].trim()] = number
            }
            val power = values["p"] ?: return null
            return ThreePhaseElectrical(
                powerKw = power,
                voltageL1 = values["u1"] ?: 0.0,
                voltageL2 = values["u2"] ?: 0.0,
                voltageL3 = values["u3"] ?: 0.0,
                currentL1 = values["i1"] ?: 0.0,
                currentL2 = values["i2"] ?: 0.0,
                currentL3 = values["i3"] ?: 0.0,
                powerFactorL1 = values["pf1"] ?: 0.0,
                powerFactorL2 = values["pf2"] ?: 0.0,
                powerFactorL3 = values["pf3"] ?: 0.0,
                totalPowerKw = values["tp"] ?: power,
                energyWh = values["e"] ?: 0.0,
                powerL1Kw = values["p1"] ?: 0.0,
                powerL2Kw = values["p2"] ?: 0.0,
                powerL3Kw = values["p3"] ?: 0.0,
            )
        }
    }
}
