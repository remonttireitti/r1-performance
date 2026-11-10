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
 *   3. Lähettää arvot tabletille kahdella tavalla:
 *      - BLE-ilmoituksena (NimBLE)
 *      - UDP-datagrammina WiFi-verkossa
 *
 * BLE-palvelu:
 *   Palvelu  FFE0, ilmoitusominaisuus FFE1.
 *
 * JSON-viestin muoto (sama, mitä Androidin PowerMeterUdpClient jäsentää):
 *   {"p":12.34,"tp":12.34,"p1":4.1,"p2":4.1,"p3":4.1,
 *    "u1":231.0,"u2":229.5,"u3":230.8,
 *    "i1":18.2,"i2":17.9,"i3":18.4,
 *    "pf1":0.94,"pf2":0.93,"pf3":0.94,"e":145230}
 *
 *   p   = kokonaispätöteho (kW)
 *   tp  = kokonaispätöteho (kW), alias p:lle (yhteensopivuus)
 *   p1..p3  = vaihekohtaiset pätötehot (kW)
 *   u1..u3  = vaihejännitteet (V)
 *   i1..i3  = vaihevirrat (A)
 *   pf1..pf3 = tehotoimijat (cos φ)
 *   e   = kertynyt energiamäärä (Wh)
 *
 * NimBLEä käytetään Bluedroidin sijaan, koska ESP32 Mini + WiFi + BLE
 * samanaikaisesti vie liikaa RAM-muistia Bluedroidilla.
 *
 * Vaihtuvuus välillä 1-vaihe ja 3-vaihe hoidetaan config.h:n PHASE_MODE-
 * määrittelyllä.
 */

#include <Arduino.h>
#include <NimBLEDevice.h>
#include <WiFi.h>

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

NimBLECharacteristic *notifyCharacteristic = nullptr;
uint32_t lastPublish = 0;
uint32_t lastValidRead = 0;

constexpr uint32_t PUBLISH_INTERVAL = PUBLISH_INTERVAL_MS;
constexpr uint32_t STALE_TIMEOUT = STALE_TIMEOUT_MS;

/** WiFi-yhteyden tila. */
bool wifiConnected = false;
uint32_t lastWifiAttempt = 0;
constexpr uint32_t WIFI_RETRY_INTERVAL = WIFI_RECONNECT_INTERVAL_MS;

#if PHASE_MODE == 1
constexpr uint8_t PHASE_COUNT = 1;
#else
constexpr uint8_t PHASE_COUNT = 3;
#endif

constexpr uint8_t PHASE_ADDRESSES[3] = {PZEM_ADDR_1, PZEM_ADDR_2, PZEM_ADDR_3};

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

/** Muodostaa tabletille lähetettävän JSON-viestin. */
String buildPayload() {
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

/** BLE-palvelun aloitus (NimBLE). */
void startBle() {
    NimBLEDevice::init(BLE_DEVICE_NAME);
    NimBLEDevice::setPower(ESP_PWR_LVL_P9);

    NimBLEServer *server = NimBLEDevice::createServer();

    NimBLEService *service = server->createService(BLE_SERVICE_UUID);
    notifyCharacteristic = service->createCharacteristic(
        BLE_CHARACTERISTIC_UUID,
        NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::WRITE);
    notifyCharacteristic->setValue(buildPayload().c_str());

    service->start();

    NimBLEAdvertising *advertising = NimBLEDevice::getAdvertising();
    advertising->setName(BLE_DEVICE_NAME);
    advertising->addServiceUUID(BLE_SERVICE_UUID);
    advertising->setScanResponse(true);
    advertising->start();
}

/**
 * WiFi-yhteyden luonti.
 *
 * Tyhjä SSID ohitetaan kokonaan, jotta BLE toimii yksinään kun verkkoa
 * ei ole konfiguroitu.
 */
void connectWifi() {
    if (strlen(WIFI_SSID) == 0) {
        return;
    }

    if (wifiConnected) {
        return;
    }

    Serial.printf("[R1-POWER] WiFi-yhdistetään: %s\n", WIFI_SSID);
    WiFi.mode(WIFI_STA);
    WiFi.begin(WIFI_SSID, WIFI_PASSWORD);

    const uint32_t deadline = millis() + WIFI_CONNECT_TIMEOUT_MS;
    while (millis() < deadline && WiFi.status() != WL_CONNECTED) {
        delay(250);
    }

    if (WiFi.status() == WL_CONNECTED) {
        wifiConnected = true;
        Serial.printf("[R1-POWER] WiFi yhdistetty, IP: %s\n",
                      WiFi.localIP().toString().c_str());
    } else {
        wifiConnected = false;
        Serial.println("[R1-POWER] WiFi-yhdistys epäonnistui, yritetään myöhemmin");
    }
}

/**
 * Lähettää mittausarvot UDP:lla.
 *
 * Kohde on oletuksena broadcast, jotta tabletti löytää mittasalkan myös
 * silloin kun 4G-modeemin DHCP vaihtaa sille IP-osoitteen. Unicast-tila
 * (UDP_BROADCAST = 0) käyttää config.h:ssä annettua osoitetta.
 */
void publishUdp(const String &payload) {
    if (!wifiConnected) {
        return;
    }

    IPAddress target;
    if (UDP_BROADCAST) {
        target = IPAddress(255, 255, 255, 255);
    } else if (strlen(UDP_TARGET_IP) == 0) {
        return;
    } else {
        // IPAddress ei hyväksy const char* -osoitetta suoraan tässä
        // ESP32-kehyksen versiossa, joten jaksennetaan osoite itse.
        uint8_t octets[4] = {0, 0, 0, 0};
        int parsed = sscanf(UDP_TARGET_IP, "%u.%u.%u.%u",
                            &octets[0], &octets[1], &octets[2], &octets[3]);
        if (parsed != 4) {
            Serial.printf("[R1-POWER] Virheellinen UDP-kohdeosoite: %s\n", UDP_TARGET_IP);
            return;
        }
        target = IPAddress(octets[0], octets[1], octets[2], octets[3]);
    }

    WiFiUDP udp;
    if (!udp.begin(UDP_LOCAL_PORT)) {
        Serial.println("[R1-POWER] UDP-portin avaus epäonnistui");
        return;
    }
    udp.beginPacket(target, UDP_TARGET_PORT);
    udp.write(reinterpret_cast<const uint8_t *>(payload.c_str()), payload.length());
    udp.endPacket();
    udp.stop();
}

} // namespace

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.println("[R1-POWER] kaynnistys");

    pinMode(PZEM_DE_PIN, OUTPUT);
    digitalWrite(PZEM_DE_PIN, LOW);

    Serial2.begin(PZEM_BAUD, SERIAL_8N1, PZEM_RX_PIN, PZEM_TX_PIN);

    startBle();
    Serial.println("[R1-POWER] BLE-palvelu kaynnissa");

    connectWifi();
    lastWifiAttempt = millis();

    // Ensimmäinen luku heti kaynnistyksessa, jotta tabletti saa arvot
    // valittomasti.
    readMeter();
    lastPublish = millis();
}

void loop() {
    const uint32_t now = millis();

    // WiFi-yhteyden yllapito: uudelleenyhdistetaan katkoksen jalkeen.
    if (wifiConnected && WiFi.status() != WL_CONNECTED) {
        wifiConnected = false;
        Serial.println("[R1-POWER] WiFi-yhteys katkesi");
    }
    if (!wifiConnected && now - lastWifiAttempt >= WIFI_RETRY_INTERVAL) {
        lastWifiAttempt = now;
        connectWifi();
    }

    if (now - lastPublish >= PUBLISH_INTERVAL) {
        lastPublish = now;
        readMeter();

        if (meter.anyValid) {
            lastValidRead = now;
        } else if (now - lastValidRead > STALE_TIMEOUT) {
            // Pitkaan virheellinen luku: nollaa arvot, jotta tabletti ei
            // nayta vanhentunutta COP-lukemaa.
            meter = MeterState();
        }

        const String payload = buildPayload();

        if (notifyCharacteristic != nullptr) {
            notifyCharacteristic->setValue(payload.c_str());
            notifyCharacteristic->notify();
        }

        publishUdp(payload);
    }

    delay(10);
}
