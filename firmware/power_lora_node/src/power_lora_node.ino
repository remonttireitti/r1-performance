/*
 * R1 Mittari - Heltec WiFi LoRa 32 V3 sähkömittari (3x PZEM-004T v3.0).
 *
 * Lukee kolme PZEM-004T-moduulia (osoitteet 0x01, 0x02, 0x03) sarjaväylältä,
 * näyttää vaiheiden jännitteet, virrat ja tehot OLED-näytöllä sekä lähettää
 * tiedot LoRa-verkkoon (869,525 MHz) V4-pääyksikölle.
 */

#include <Arduino.h>
#include <math.h>
#include <SPI.h>
#include <Wire.h>
#include <RadioLib.h>
#include <SSD1306Wire.h>

#include "r1_lora.h"

// PZEM-004T sarjaväylä Heltec LoRa V3:lla:
// Musta = GND, Valkoinen = TX -> GPIO 48, Vihreä = RX -> GPIO 47, Punainen = 3V3
#define PZEM_RX_PIN 48
#define PZEM_TX_PIN 47
#define PZEM_BAUD 9600

// Heltec WiFi LoRa 32 V3 sisäänrakennetun OLED-näytön pinnit
#define OLED_SDA_PIN 17
#define OLED_SCL_PIN 18
#define OLED_RST_PIN 21
#define VEXT_PIN 36

namespace {

constexpr uint8_t PHASE_ADDRESSES[3] = {0x01, 0x02, 0x03};

struct PzemReading {
    bool valid = false;
    float voltage = 0.0f;
    float current = 0.0f;
    float power = 0.0f;
    float energy = 0.0f;
    float frequency = 0.0f;
    float powerFactor = 0.0f;
};

SX1262 radio = new Module(R1_LORA_CS_PIN, R1_LORA_DIO1_PIN, R1_LORA_RST_PIN, R1_LORA_BUSY_PIN);
SSD1306Wire display(0x3c, OLED_SDA_PIN, OLED_SCL_PIN);

uint32_t lastSend = 0;

uint16_t modbusCrc(const uint8_t *buf, size_t len) {
    uint16_t crc = 0xFFFF;
    for (size_t pos = 0; pos < len; pos++) {
        crc ^= static_cast<uint16_t>(buf[pos]);
        for (int i = 8; i != 0; i--) {
            if ((crc & 0x0001) != 0) {
                crc >>= 1;
                crc ^= 0xA001;
            } else {
                crc >>= 1;
            }
        }
    }
    return crc;
}

PzemReading readPzem(uint8_t addr) {
    PzemReading out;

    while (Serial2.available()) {
        Serial2.read();
    }

    uint8_t req[8] = {addr, 0x04, 0x00, 0x00, 0x00, 0x0A, 0x00, 0x00};
    const uint16_t crc = modbusCrc(req, 6);
    req[6] = crc & 0xFF;
    req[7] = (crc >> 8) & 0xFF;

    Serial2.write(req, 8);
    Serial2.flush();

    uint8_t resp[25];
    size_t idx = 0;
    const uint32_t start = millis();
    while ((millis() - start) < 150 && idx < sizeof(resp)) {
        if (Serial2.available()) {
            resp[idx++] = static_cast<uint8_t>(Serial2.read());
        }
    }

    if (idx != 25 || resp[0] != addr || resp[1] != 0x04 || resp[2] != 0x14) {
        return out;
    }

    const uint16_t respCrc = modbusCrc(resp, 23);
    if ((respCrc & 0xFF) != resp[23] || ((respCrc >> 8) & 0xFF) != resp[24]) {
        return out;
    }

    auto u16 = [&](int offset) -> uint16_t {
        return (static_cast<uint16_t>(resp[offset]) << 8) | resp[offset + 1];
    };
    auto u32 = [&](int offset) -> uint32_t {
        return (static_cast<uint32_t>(resp[offset + 2]) << 24) |
               (static_cast<uint32_t>(resp[offset + 3]) << 16) |
               (static_cast<uint32_t>(resp[offset]) << 8) |
               static_cast<uint32_t>(resp[offset + 1]);
    };

    out.voltage = u16(3) * 0.1f;
    out.current = u32(5) * 0.001f;
    out.power = u32(9) * 0.1f;
    out.energy = static_cast<float>(u32(13));
    out.frequency = u16(17) * 0.1f;
    out.powerFactor = u16(19) * 0.01f;
    out.valid = true;
    return out;
}

void initOled() {
    pinMode(VEXT_PIN, OUTPUT);
    digitalWrite(VEXT_PIN, LOW);
    pinMode(OLED_RST_PIN, OUTPUT);
    digitalWrite(OLED_RST_PIN, LOW);
    delay(20);
    digitalWrite(OLED_RST_PIN, HIGH);
    delay(50);

    display.init();
    display.flipScreenVertically();
    display.setFont(ArialMT_Plain_10);
}

bool beginRadio() {
    SPI.begin(R1_LORA_SCK_PIN, R1_LORA_MISO_PIN, R1_LORA_MOSI_PIN, R1_LORA_CS_PIN);
    const int state = radio.begin(
        R1_LORA_FREQ_MHZ,
        R1_LORA_BW_KHZ,
        R1_LORA_SF,
        R1_LORA_CR,
        R1_LORA_SYNC,
        R1_LORA_POWER_NODE_DBM,
        R1_LORA_PREAMBLE);
    radio.setDio2AsRfSwitch(true);
    radio.setTCXO(1.8);
    if (state != RADIOLIB_ERR_NONE) {
        Serial.printf("[R1-POWER-LORA] LoRa-alustus epaonnistui: %d\n", state);
        return false;
    }
    return true;
}

}  // namespace

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.println("[R1-POWER-LORA] kaynnistys");

    initOled();
    display.clear();
    display.drawString(0, 0, "R1 Sahkomittari LoRa");

    Serial2.begin(PZEM_BAUD, SERIAL_8N1, PZEM_RX_PIN, PZEM_TX_PIN);

    if (beginRadio()) {
        display.drawString(0, 14, "LoRa OK (869.525 MHz)");
    } else {
        display.drawString(0, 14, "LoRa VIRHE!");
    }
    display.display();
    delay(800);
}

void loop() {
    const uint32_t now = millis();
    if (now - lastSend < R1_LORA_SEND_INTERVAL_MS) {
        delay(20);
        return;
    }
    lastSend = now;

    R1LoraPower pkt = {};
    pkt.magic = R1_LORA_MAGIC_POWER;
    pkt.node = R1_LORA_NODE_POWER;

    float v[3] = {0}, i[3] = {0}, p[3] = {0};
    uint32_t totalWh = 0;

    for (uint8_t idx = 0; idx < 3; idx++) {
        const PzemReading r = readPzem(PHASE_ADDRESSES[idx]);
        if (!r.valid) continue;

        pkt.valid |= static_cast<uint8_t>(1u << idx);
        v[idx] = r.voltage;
        i[idx] = r.current;
        p[idx] = r.power;

        pkt.u_dV[idx] = static_cast<uint16_t>(lroundf(r.voltage * 10.0f));
        pkt.i_cA[idx] = static_cast<uint16_t>(lroundf(r.current * 100.0f));
        pkt.p_dW[idx] = static_cast<int32_t>(lroundf(r.power * 10.0f));
        pkt.pf_pct[idx] = static_cast<uint8_t>(lroundf(r.powerFactor * 100.0f));
        totalWh += static_cast<uint32_t>(r.energy);
    }
    pkt.energy_Wh = totalWh;

    const int state = radio.transmit(reinterpret_cast<uint8_t *>(&pkt), sizeof(pkt));
    Serial.printf("[R1-POWER-LORA] lahetetty valid=0x%02x state=%d\n", pkt.valid, state);

    display.clear();
    display.drawString(0, 0,  "L1: " + String(v[0], 0) + "V " + String(i[0], 1) + "A " + String(p[0], 0) + "W");
    display.drawString(0, 13, "L2: " + String(v[1], 0) + "V " + String(i[1], 1) + "A " + String(p[1], 0) + "W");
    display.drawString(0, 26, "L3: " + String(v[2], 0) + "V " + String(i[2], 1) + "A " + String(p[2], 0) + "W");
    display.drawLine(0, 40, 128, 40);
    const float totKw = (p[0] + p[1] + p[2]) / 1000.0f;
    display.drawString(0, 45, "YHT: " + String(totKw, 2) + " kW " + (state == RADIOLIB_ERR_NONE ? "[OK]" : "[ERR]"));
    display.display();
}
