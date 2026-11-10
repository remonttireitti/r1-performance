#ifndef CONFIG_H
#define CONFIG_H

/*
 * R1 Mittari - mittasalkun (ESP32 + 3 x PZEM-004T v3.0) konfiguraatio.
 *
 * Muokkaa nämä ennen firmwaren flashausta.
 */

// ---------------------------------------------------------------------------
// BLE
// ---------------------------------------------------------------------------

// Laitteen nimi, jota Android-sovellus etsii (PowerMeterBleClient.PROBE_NAME_MARKER).
#define BLE_DEVICE_NAME "R1-POWER"

// Oma palvelu mittasalkulle. EI sama kuin Testo-antureiden FFF0, jotta
// mittasalkku ei sekoitu lämpötila/paineantureiden skannaukseen.
#define BLE_SERVICE_UUID "0000ffe0-0000-1000-8000-00805f9b34fb"
#define BLE_CHARACTERISTIC_UUID "0000ffe1-0000-1000-8000-00805f9b34fb"

// ---------------------------------------------------------------------------
// Syöttö / vaiheet
// ---------------------------------------------------------------------------

/*
 * PHASE_MODE:
 *   1 = 1-vaiheinen syöttö. Vain PZEM-moduuli #1 on kytketty ja luetaan.
 *   3 = 3-vaiheinen syöttö. Kaikki kolme PZEM-moduulia luetaan, kukin yksi
 *       vaihe (L1/L2/L3), ja tehot summataan.
 *
 * HUOM: 3-vaihetilassa PZEM-moduulien Modbus-osoitteiden on oltava eri
 * (0xA0, 0xA1, 0xA2), koska kaikki ovat samalla Modbus-ketjulla.
 */
#define PHASE_MODE 3

// ---------------------------------------------------------------------------
// PZEM-004T v3.0 - Modbus RTU
// ---------------------------------------------------------------------------

// RS485-väylä. ESP32:n HardwareSerial2.
#define PZEM_UART_NUM 2
#define PZEM_RX_PIN 16
#define PZEM_TX_PIN 17
// DE/RE-kortin suuntakytkin (HIGH = lähetys).
#define PZEM_DE_PIN 5

#define PZEM_BAUD 9600
#define PZEM_SERIAL_TIMEOUT_MS 1200

// Modbus-osoitteet ketjulla (vain 3-vaihetilassa käytössä).
#define PZEM_ADDR_1 0xA0
#define PZEM_ADDR_2 0xA1
#define PZEM_ADDR_3 0xA2

// ---------------------------------------------------------------------------
// Lähetys
// ---------------------------------------------------------------------------

// Kuinka monta kertaa sekunnissa mittaus lähetetään BLE-ilmoituksena.
#define PUBLISH_INTERVAL_MS 1000

// ---------------------------------------------------------------------------
// Taustavalot / hätätilkut
// ---------------------------------------------------------------------------

// Lyhyt ilmoitus tyhjästä / virheellisestä datasta, jotta tabletti ei
// näytä vanhentuneita arvoja turhan pitkään.
#define STALE_TIMEOUT_MS 5000

#endif // CONFIG_H
