/*
 * R1 Mittari - ESP32-mittasalkun firmware.
 *
 * Laitteisto:
 *   ESP32 Mini
 *   3 x PZEM-004T v3.0 (Modbus RTU, RS485-ketju)
 *
 * Firmwaren tehtävä:
 *   1. Luee PZEM-moduuleista jännitteet, virrat, pätötehot ja tehotoimijat.
 *   2. Laskee yhteisen pätötehon (1- tai 3-vaihetila).
 *   3. Lähettää arvot tabletille BLE-ilmoituksena kompaktina JSON-objektina.
 *
 * BLE-palvelu:
 *   Palvelu  FFE0, ilmoitusominaisuus FFE1.
 *
 * JSON-viestin muoto (sama, mitä Androidin PowerMeterBleClient jäsentää):
 *   {"p":12.34,"u1":231.0,"u2":229.5,"u3":230.8,"i1":18.2,"i2":17.9,"i3":18.4,
 *    "pf1":0.94,"pf2":0.93,"pf3":0.94,"tp":12.34}
 *
 *   p   = kokonaispätöteho (kW)
 *   tp  = kokonaispätöteho (kW), alias p:lle (yhteensopivuus)
 *   u1..u3  = vaihejännitteet (V)
 *   i1..i3  = vaihevirrat (A)
 *   pf1..pf3 = tehotoimijat (cos φ)
 *
 * HUOM: nimellä "tp" (total power) oleva arvo on pätöteho, ei näennäisteho.
 * Vaihtuvuus välillä 1-vaihe ja 3-vaihe hoidetaan config.h:n PHASE_MODE-
 * määrittelyllä.
 */

#include <Arduino.h>
#include <BLE2902.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>

#include "config.h"
#include "pzem004t.h"

// ---------------------------------------------------------------------------
// Tilat
// ---------------------------------------------------------------------------

namespace {

/** Yhden vaiheen mittausarvot. */
struct Phase {
    float voltage = 0.0f;
    float current = 0.0f;
    float powerFactor = 0.0f;
    float power = 0.0f;   // W
    bool valid = false;
};

/** Koko mittasalkun tila. */
struct MeterState {
    Phase phase[3];
    float totalPowerKw = 0.0f;
    uint32_t totalEnergyWh = 0;
    bool anyValid = false;
};

MeterState meter;

BLECharacteristic *notifyCharacteristic = nullptr;
uint32_t lastPublish = 0;
uint32_t lastValidRead = 0;

constexpr uint32_t PUBLISH_INTERVAL = PUBLISH_INTERVAL_MS;
constexpr uint32_t STALE_TIMEOUT = STALE_TIMEOUT_MS;

#if PHASE_MODE == 1
constexpr uint8_t PHASE_COUNT = 1;
constexpr uint8_t PHASE_ADDRESSES[3] = {PZEM_ADDR_1, PZEM_ADDR_2, PZEM_ADDR_3};
#else
constexpr uint8_t PHASE_COUNT = 3;
constexpr uint8_t PHASE_ADDRESSES[3] = {PZEM_ADDR_1, PZEM_ADDR_2, PZEM_ADDR_3};
#endif

/**
 * Lukee kaikki vaiheet ja päivittää kokonaistilan.
 *
 * @return true, jos ainakin yksi vaihe luettiin onnistuneesti
 */
bool readMeter() {
    MeterState updated;
    float totalPowerW = 0.0f;
    uint32_t totalEnergyWh = 0;

    for (uint8_t i = 0; i < PHASE_COUNT; i++) {
        const Pzem004t::Reading reading = Pzem004t::read(PHASE_ADDRESSES[i]);
        if (!reading.valid) {
            continue;
        }
        updated.phase[i].voltage = reading.voltage;
        updated.phase[i].current = reading.current;
        updated.phase[i].powerFactor = reading.powerFactor;
        updated.phase[i].power = reading.power;
        updated.phase[i].valid = true;

        totalPowerW += reading.power;
        totalEnergyWh += static_cast<uint32_t>(reading.energy);
        updated.anyValid = true;
    }

    updated.totalPowerKw = totalPowerW / 1000.0f;
    updated.totalEnergyWh = totalEnergyWh;

    meter = updated;
    return meter.anyValid;
}

/** Muodostaa Androidille lähetettävän JSON-viestin. */
String buildPayload() {
    // Aputulosteet ilman turhaa pilkkua.
    char buffer[320];
    const float p = meter.totalPowerKw;
    const float p1 = meter.phase[0].power / 1000.0f;
    const float p2 = meter.phase[1].power / 1000.0f;
    const float p3 = meter.phase[2].power / 1000.0f;
    snprintf(buffer, sizeof(buffer),
             "{\"p\":%.3f,\"tp\":%.3f,"
             "\"p1\":%.3f,\"p2\":%.3f,\"p3\":%.3f,"
             "\"u1\":%.1f,\"u2\":%.1f,\"u3\":%.1f,"
             "\"i1\":%.2f,\"i2\":%.2f,\"i3\":%.2f,"
             "\"pf1\":%.2f,\"pf2\":%.2f,\"pf3\":%.2f,"
             "\"e\":%lu}",
             p, p,
             p1, p2, p3,
             meter.phase[0].voltage, meter.phase[1].voltage, meter.phase[2].voltage,
             meter.phase[0].current, meter.phase[1].current, meter.phase[2].current,
             meter.phase[0].powerFactor, meter.phase[1].powerFactor,
             meter.phase[2].powerFactor,
             static_cast<unsigned long>(meter.totalEnergyWh));
    return String(buffer);
}

/** BLE-palvelun aloitus. */
void startBle() {
    BLEDevice::init(BLE_DEVICE_NAME);
    BLEDevice::setPower(ESP_PWR_LVL_P9);

    BLEServer *server = BLEDevice::createServer();
    server->setConnectID(0);

    BLEService *service = server->createService(BLE_SERVICE_UUID);
    notifyCharacteristic = service->createCharacteristic(
        BLE_CHARACTERISTIC_UUID,
        BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY |
            BLECharacteristic::PROPERTY_WRITE);
    notifyCharacteristic->setValue(buildPayload().c_str());

    // Indikaattori: tabletti saa vahvistuksen, että mittaus onnistui.
    BLEDescriptor *descriptor = notifyCharacteristic->createDescriptor(
        "2902", BLEDescriptor::PROPERTY_NOTIFY);
    (void)descriptor;

    service->start();

    BLEAdvertising *advertising = BLEDevice::getAdvertising();
    advertising->setName(BLE_DEVICE_NAME);
    advertising->addServiceUUID(BLE_SERVICE_UUID);
    advertising->setScanResponse(true);
    advertising->start();
}

} // namespace

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.println("[R1-POWER] käynnistys");

    pinMode(PZEM_DE_PIN, OUTPUT);
    digitalWrite(PZEM_DE_PIN, LOW);

    Serial2.begin(PZEM_BAUD, SERIAL_8N1, PZEM_RX_PIN, PZEM_TX_PIN);

    startBle();
    Serial.println("[R1-POWER] BLE-palvelu käynnissä");

    // Ensimmäinen luku heti käynnistyksessä, jotta tabletti saa arvot
    // välittömästi.
    readMeter();
    lastPublish = millis();
}

void loop() {
    const uint32_t now = millis();

    if (now - lastPublish >= PUBLISH_INTERVAL) {
        lastPublish = now;
        readMeter();

        if (notifyCharacteristic != nullptr) {
            if (meter.anyValid) {
                lastValidRead = now;
            } else if (now - lastValidRead > STALE_TIMEOUT) {
                // Pitkään virheellinen luku: nollaa arvot, jotta tabletti ei
                // näytä vanhentunutta COP-lukemaa.
                meter = MeterState();
            }
            notifyCharacteristic->setValue(buildPayload().c_str());
            notifyCharacteristic->notify();
        }
    }

    delay(10);
}
