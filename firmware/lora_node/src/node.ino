/*
 * R1 Mittari – Heltec Wireless Stick Lite V3 etäsolmu.
 *
 * Lukee enintään neljä PT1000-anturia ja lähettää tuloksen LoRalla
 * pääyksikölle. Oletus on kaksi kanavaa (väliaine sisään ja ulos).
 */

#include <Arduino.h>
#include <math.h>
#include <SPI.h>
#include <RadioLib.h>
#include <Adafruit_MAX31865.h>

#include "r1_lora.h"
#include "config.h"

namespace {

Adafruit_MAX31865 rtd1(CS_1_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtd2(CS_2_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtd3(CS_3_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtd4(CS_4_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 *rtds[R1_LORA_CHANNELS] = {&rtd1, &rtd2, &rtd3, &rtd4};

SX1262 radio = new Module(R1_LORA_CS_PIN, R1_LORA_DIO1_PIN, R1_LORA_RST_PIN, R1_LORA_BUSY_PIN);

uint32_t lastSend = 0;
uint32_t lastRtdRetry[R1_LORA_CHANNELS] = {0, 0, 0, 0};
constexpr uint32_t SENSOR_RETRY_MS = 3000;

constexpr int kChannels = NODE_CHANNELS < 1
                              ? 1
                              : (NODE_CHANNELS > R1_LORA_CHANNELS ? R1_LORA_CHANNELS : NODE_CHANNELS);

void maybeRecoverRtd(Adafruit_MAX31865 &rtd, int index, uint32_t now) {
    if (now - lastRtdRetry[index] < SENSOR_RETRY_MS) return;
    lastRtdRetry[index] = now;
    rtd.clearFault();
    rtd.begin(MAX31865_2WIRE);
}

bool readRtd(Adafruit_MAX31865 &rtd, int index, uint32_t now, int16_t &cC) {
    const float celsius = rtd.temperature(RTD_NOMINAL_OHM, RTD_REF_OHM);
    const uint8_t fault = rtd.readFault();
    if (fault != 0 || isnan(celsius) || isinf(celsius) || celsius < RTD_MIN_C || celsius > RTD_MAX_C) {
        rtd.clearFault();
        maybeRecoverRtd(rtd, index, now);
        return false;
    }
    const int scaled = static_cast<int>(lroundf(celsius * 100.0f));
    if (scaled < -32768 || scaled > 32767) return false;
    cC = static_cast<int16_t>(scaled);
    return true;
}

void fillPacket(R1LoraTemps &pkt) {
    pkt.magic = R1_LORA_MAGIC;
    pkt.node = NODE_ID;
    pkt.valid = 0;
    const uint32_t now = millis();
    for (int i = 0; i < R1_LORA_CHANNELS; i++) {
        pkt.t_cC[i] = 0;
        if (i >= kChannels) continue;
        int16_t cC = 0;
        if (readRtd(*rtds[i], i, now, cC)) {
            pkt.valid |= static_cast<uint8_t>(1u << i);
            pkt.t_cC[i] = cC;
        }
    }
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
        Serial.printf("[R1-SOLMU] LoRa-alustus epaonnistui: %d\n", state);
        return false;
    }
    return true;
}

}  // namespace

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.printf("[R1-SOLMU] kaynnistys id=%d (%s) kanavia=%d\n", NODE_ID, NODE_NAME, kChannels);
    for (int i = 0; i < kChannels; i++) {
        rtds[i]->begin(MAX31865_2WIRE);
    }
    beginRadio();
}

void loop() {
    const uint32_t now = millis();
    if (now - lastSend < R1_LORA_SEND_INTERVAL_MS) {
        delay(10);
        return;
    }
    lastSend = now;
    R1LoraTemps pkt;
    fillPacket(pkt);
    const int state = radio.transmit(reinterpret_cast<uint8_t *>(&pkt), sizeof(pkt));
    if (state != RADIOLIB_ERR_NONE) {
        Serial.printf("[R1-SOLMU] lahetys epaonnistui: %d\n", state);
    } else {
        Serial.printf("[R1-SOLMU] lahetetty valid=0x%02x\n", pkt.valid);
    }
}
