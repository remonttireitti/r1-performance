/*
 * R1 Mittari - ESP32-paineanturit.
 *
 * Laitteisto: Heltec WiFi LoRa 32 V4 (ESP32-S3) + ADS1015 (3,3 V,
 * PGA ±4,096 V), kaksi Carel SPKT00B6P0 -lähetintä ja neljä
 * 2-johtimista PT1000-anturia MAX31865-moduuleilla (erillinen SPI).
 * LoRa vastaanottaa keruu-, lauhde- ja sähkömittaussolmujen tiedot.
 * Viesti lähetetään UDP 47811 -JSON-pakettina tabletille/PC:lle.
 *
 * Nollausta ei tehdä käynnistyksessä. Tabletti lähettää komennon
 * {"cmd":"zero","t":<unix>} siihen porttiin, josta tämä laite lähettää.
 * Keskiarvo noin 2 s. Kanava hylätään, jos korjaamaton paine on yli
 * ±0,5 bar. Hyväksytty korjaus jää NVS:ään.
 */

#include <Arduino.h>
#include <Preferences.h>
#include <WiFi.h>
#include <WiFiUdp.h>
#include <string.h>

#include <SPI.h>
#include <RadioLib.h>
#include <Adafruit_MAX31865.h>

#include "ads1015.h"
#include "config.h"
#include "oled.h"
#include "r1_lora.h"

namespace {

constexpr float DIVIDER_GAIN =
    DIVIDER_BOTTOM_OHM / (DIVIDER_TOP_OHM + DIVIDER_BOTTOM_OHM);

struct Channel {
    float ratio = 0.0f;
    float unclampedBar = 0.0f;
    float bar = 0.0f;
    bool fault = false;
};

struct TempReading {
    bool ok = false;
    float celsius = 0.0f;
};

struct Reading {
    bool adcOk = false;
    Channel low;
    Channel high;
    float supplyVolts = 0.0f;
    bool supplyFault = true;
    float vLow = 0.0f;
    float vHigh = 0.0f;
    float vSupply = 0.0f;
    TempReading tSuction;
    TempReading tDischarge;
    TempReading tExpansion;
    TempReading tLiquid;
};

Ads1015 adc;
Adafruit_MAX31865 rtdSuction(CS_SUCTION_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtdDischarge(CS_DISCHARGE_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtdExpansion(CS_EXPANSION_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
Adafruit_MAX31865 rtdLiquid(CS_LIQUID_PIN, RTD_MOSI_PIN, RTD_MISO_PIN, RTD_SCK_PIN);
SX1262 radio = new Module(R1_LORA_CS_PIN, R1_LORA_DIO1_PIN, R1_LORA_RST_PIN, R1_LORA_BUSY_PIN);
volatile bool loraFlag = false;

struct RemoteNode {
    TempReading ch[R1_LORA_CHANNELS];
    uint32_t receivedAt = 0;
};

struct RemotePower {
    R1LoraPower data;
    uint32_t receivedAt = 0;
};

RemoteNode remoteLauhde;
RemoteNode remoteKeruu;
RemotePower remotePower;
Preferences prefs;
WiFiUDP udp;
bool udpOpen = false;
bool wifiConnected = false;
uint32_t lastWifiAttempt = 0;
uint32_t lastPublish = 0;

float nvsOffsetLow = 0.0f;
float nvsOffsetHigh = 0.0f;
uint32_t zeroAt = 0;
bool zeroed = false;
bool adcReady = false;
uint32_t lastAdcRetry = 0;
uint32_t lastRtdRetry[4] = {0, 0, 0, 0};
constexpr uint32_t SENSOR_RETRY_MS = 3000;

float clampf(float value, float lo, float hi) {
    if (value < lo) return lo;
    if (value > hi) return hi;
    return value;
}

float unclampedBar(float ratio, float offset) {
    return (ratio - RATIO_AT_ZERO) / RATIO_SPAN * PRESSURE_RANGE_BAR + offset;
}

bool acceptsZero(float bar) {
    return bar >= -ZERO_ACCEPT_BAR && bar <= ZERO_ACCEPT_BAR;
}

Channel makeChannel(float vChannel, float vSupply, float calOffset, float nvsOffset) {
    Channel channel;
    if (vSupply < 0.05f) {
        channel.fault = true;
        return channel;
    }
    channel.ratio = vChannel / vSupply;
    if (channel.ratio < FAULT_RATIO_MIN || channel.ratio > FAULT_RATIO_MAX) {
        channel.fault = true;
    }
    channel.unclampedBar = unclampedBar(channel.ratio, calOffset);
    channel.bar = clampf(channel.unclampedBar + nvsOffset, CLAMP_MIN_BAR, CLAMP_MAX_BAR);
    return channel;
}

Reading compute(float vLow, float vHigh, float vSupply, bool adcOk) {
    Reading reading;
    reading.adcOk = adcOk;
    reading.vLow = vLow;
    reading.vHigh = vHigh;
    reading.vSupply = vSupply;
    if (!adcOk) {
        reading.supplyFault = true;
        reading.low.fault = true;
        reading.high.fault = true;
        return reading;
    }
    reading.supplyVolts = vSupply / DIVIDER_GAIN;
    reading.supplyFault =
        reading.supplyVolts < SUPPLY_MIN_V || reading.supplyVolts > SUPPLY_MAX_V;
    reading.low = makeChannel(vLow, vSupply, CAL_OFFSET_LOW_BAR, nvsOffsetLow);
    reading.high = makeChannel(vHigh, vSupply, CAL_OFFSET_HIGH_BAR, nvsOffsetHigh);
    if (reading.supplyFault) {
        reading.low.fault = true;
        reading.high.fault = true;
    }
    return reading;
}

bool readTrio(float &vLow, float &vHigh, float &vSupply) {
    float values[3] = {0, 0, 0};
    const uint8_t channels[3] = {CH_LOW, CH_HIGH, CH_SUPPLY};
    for (uint8_t i = 0; i < 3; i++) {
        float volts = 0.0f;
        if (!adc.readVolts(channels[i], volts)) return false;
        values[i] = volts;
    }
    vLow = values[0];
    vHigh = values[1];
    vSupply = values[2];
    return true;
}

Reading averageFor(uint32_t durationMs, int minSamples) {
    const uint32_t start = millis();
    double sumLow = 0;
    double sumHigh = 0;
    double sumSupply = 0;
    int count = 0;
    do {
        float vLow = 0, vHigh = 0, vSupply = 0;
        if (readTrio(vLow, vHigh, vSupply)) {
            sumLow += vLow;
            sumHigh += vHigh;
            sumSupply += vSupply;
            count++;
        }
        if (durationMs == 0) break;
        delay(5);
    } while (millis() - start < durationMs);
    if (count < minSamples) return compute(0, 0, 0, false);
    return compute(
        static_cast<float>(sumLow / count),
        static_cast<float>(sumHigh / count),
        static_cast<float>(sumSupply / count),
        true);
}

Reading readPublishSample() {
    double sumLow = 0, sumHigh = 0, sumSupply = 0;
    int count = 0;
    for (int i = 0; i < ADC_SAMPLES; i++) {
        float vLow = 0, vHigh = 0, vSupply = 0;
        if (!readTrio(vLow, vHigh, vSupply)) continue;
        sumLow += vLow;
        sumHigh += vHigh;
        sumSupply += vSupply;
        count++;
    }
    if (count == 0) return compute(0, 0, 0, false);
    return compute(
        static_cast<float>(sumLow / count),
        static_cast<float>(sumHigh / count),
        static_cast<float>(sumSupply / count),
        true);
}

void loadOffsets() {
    prefs.begin("r1pressure", true);
    nvsOffsetLow = prefs.getFloat("off_low", 0.0f);
    nvsOffsetHigh = prefs.getFloat("off_high", 0.0f);
    zeroAt = prefs.getUInt("zero_at", 0);
    zeroed = prefs.getBool("zeroed", false);
    prefs.end();
    Serial.printf("[R1-PAINE] NVS nollaus=%d t=%lu off=%.4f/%.4f\n",
                  zeroed ? 1 : 0,
                  static_cast<unsigned long>(zeroAt),
                  nvsOffsetLow,
                  nvsOffsetHigh);
}

void storeOffsets(float low, float high, uint32_t stamp) {
    nvsOffsetLow = low;
    nvsOffsetHigh = high;
    zeroAt = stamp;
    zeroed = true;
    prefs.begin("r1pressure", false);
    prefs.putFloat("off_low", low);
    prefs.putFloat("off_high", high);
    prefs.putUInt("zero_at", stamp);
    prefs.putBool("zeroed", true);
    prefs.end();
}

void appendChannel(char *buffer, size_t size, const char *key, const Channel &channel) {
    char piece[48];
    if (channel.fault) {
        snprintf(piece, sizeof(piece), ",\"%s\":null", key);
    } else {
        snprintf(piece, sizeof(piece), ",\"%s\":%.3f", key, channel.bar);
    }
    strncat(buffer, piece, size - strlen(buffer) - 1);
}

void appendTemp(char *buffer, size_t size, const char *key, const TempReading &reading) {
    char piece[48];
    if (!reading.ok) {
        snprintf(piece, sizeof(piece), ",\"%s\":null", key);
    } else {
        snprintf(piece, sizeof(piece), ",\"%s\":%.2f", key, reading.celsius);
    }
    strncat(buffer, piece, size - strlen(buffer) - 1);
}

void maybeRecoverRtd(Adafruit_MAX31865 &rtd, int index, uint32_t now) {
    if (now - lastRtdRetry[index] < SENSOR_RETRY_MS) return;
    lastRtdRetry[index] = now;
    rtd.clearFault();
    rtd.begin(MAX31865_2WIRE);
}

TempReading readRtd(Adafruit_MAX31865 &rtd, int index, uint32_t now) {
    TempReading reading;
    const float celsius = rtd.temperature(RTD_NOMINAL_OHM, RTD_REF_OHM);
    const uint8_t fault = rtd.readFault();
    if (fault != 0 || isnan(celsius) || isinf(celsius) || celsius < RTD_MIN_C || celsius > RTD_MAX_C) {
        rtd.clearFault();
        maybeRecoverRtd(rtd, index, now);
        return reading;
    }
    reading.ok = true;
    reading.celsius = celsius + RTD_OFFSET_C;
    return reading;
}

void readTemps(Reading &reading) {
    const uint32_t now = millis();
    reading.tSuction = readRtd(rtdSuction, 0, now);
    reading.tDischarge = readRtd(rtdDischarge, 1, now);
    reading.tExpansion = readRtd(rtdExpansion, 2, now);
    reading.tLiquid = readRtd(rtdLiquid, 3, now);
}

bool beginAdc() {
    lastAdcRetry = millis();
    adcReady = adc.begin(ADS1015_ADDRESS, I2C_SDA_PIN, I2C_SCL_PIN);
    if (!adcReady) Serial.println("[R1-PAINE] I2C-alustus epaonnistui");
    else Serial.println("[R1-PAINE] I2C valmis");
    return adcReady;
}

void maybeRetryAdc(uint32_t now) {
    if (adcReady) return;
    if (now - lastAdcRetry < SENSOR_RETRY_MS) return;
    beginAdc();
}

bool remoteFresh(const RemoteNode &node, uint32_t now) {
    return node.receivedAt != 0 && (now - node.receivedAt) <= R1_LORA_STALE_MS;
}

TempReading remoteChannel(const RemoteNode &node, int index, uint32_t now) {
    if (!remoteFresh(node, now)) return TempReading();
    return node.ch[index];
}

void applyRemotePacket(const R1LoraTemps &pkt) {
    RemoteNode *node = nullptr;
    if (pkt.node == R1_LORA_NODE_LAUHDE) node = &remoteLauhde;
    else if (pkt.node == R1_LORA_NODE_KERUU) node = &remoteKeruu;
    else return;
    for (int i = 0; i < R1_LORA_CHANNELS; i++) {
        if (pkt.valid & (1u << i)) {
            node->ch[i].ok = true;
            node->ch[i].celsius = pkt.t_cC[i] / 100.0f;
        } else {
            node->ch[i].ok = false;
            node->ch[i].celsius = 0.0f;
        }
    }
    node->receivedAt = millis();
}

#if defined(ESP8266) || defined(ESP32)
ICACHE_RAM_ATTR
#endif
void onLoraFlag() {
    loraFlag = true;
}

void enableFem() {
    pinMode(FEM_LDO_PIN, OUTPUT);
    digitalWrite(FEM_LDO_PIN, HIGH);
    pinMode(FEM_CSD_PIN, OUTPUT);
    digitalWrite(FEM_CSD_PIN, HIGH);
    pinMode(FEM_CTX_PIN, OUTPUT);
    digitalWrite(FEM_CTX_PIN, LOW);
}

bool beginRadio() {
    enableFem();
    SPI.begin(R1_LORA_SCK_PIN, R1_LORA_MISO_PIN, R1_LORA_MOSI_PIN, R1_LORA_CS_PIN);
    const int state = radio.begin(
        R1_LORA_FREQ_MHZ,
        R1_LORA_BW_KHZ,
        R1_LORA_SF,
        R1_LORA_CR,
        R1_LORA_SYNC,
        R1_LORA_POWER_MASTER_DBM,
        R1_LORA_PREAMBLE);
    radio.setDio2AsRfSwitch(true);
    radio.setTCXO(1.8);
    if (state != RADIOLIB_ERR_NONE) {
        Serial.printf("[R1-PAINE] LoRa-alustus epaonnistui: %d\n", state);
        return false;
    }
    radio.setDio1Action(onLoraFlag);
    const int rx = radio.startReceive();
    if (rx != RADIOLIB_ERR_NONE) {
        Serial.printf("[R1-PAINE] LoRa-vastaanotto epaonnistui: %d\n", rx);
        return false;
    }
    Serial.println("[R1-PAINE] LoRa vastaanottaa");
    return true;
}

void pollLora() {
    if (!loraFlag) return;
    loraFlag = false;
    const size_t length = radio.getPacketLength();
    uint8_t raw[48];
    if (length == 0 || length > sizeof(raw)) {
        radio.startReceive();
        return;
    }
    const int state = radio.readData(raw, length);
    if (state == RADIOLIB_ERR_NONE && length > 0) {
        if (raw[0] == R1_LORA_MAGIC && length >= sizeof(R1LoraTemps)) {
            R1LoraTemps pkt;
            memcpy(&pkt, raw, sizeof(pkt));
            applyRemotePacket(pkt);
            Serial.printf("[R1-PAINE] LoRa solmu=%u valid=0x%02x\n", pkt.node, pkt.valid);
        } else if (raw[0] == R1_LORA_MAGIC_POWER && length >= sizeof(R1LoraPower)) {
            memcpy(&remotePower.data, raw, sizeof(R1LoraPower));
            remotePower.receivedAt = millis();
            Serial.printf("[R1-PAINE] LoRa sahko valid=0x%02x\n", remotePower.data.valid);
        }
    }
    radio.startReceive();
}

String buildPayload(const Reading &reading) {
    char buffer[1280];
    const float offLow = CAL_OFFSET_LOW_BAR + nvsOffsetLow;
    const float offHigh = CAL_OFFSET_HIGH_BAR + nvsOffsetHigh;
    snprintf(buffer, sizeof(buffer),
             "{\"v_supply\":%.3f,\"ratio_low\":%.4f,\"ratio_high\":%.4f,"
             "\"fault_low\":%d,\"fault_high\":%d,\"fault_supply\":%d,"
             "\"offset_low\":%.4f,\"offset_high\":%.4f,\"zeroed\":%d,\"zero_at\":%lu",
             reading.supplyVolts,
             reading.low.ratio,
             reading.high.ratio,
             reading.low.fault ? 1 : 0,
             reading.high.fault ? 1 : 0,
             reading.supplyFault ? 1 : 0,
             offLow,
             offHigh,
             zeroed ? 1 : 0,
             static_cast<unsigned long>(zeroAt));
    appendChannel(buffer, sizeof(buffer), "p_low", reading.low);
    appendChannel(buffer, sizeof(buffer), "p_high", reading.high);
    appendTemp(buffer, sizeof(buffer), "t_suction", reading.tSuction);
    appendTemp(buffer, sizeof(buffer), "t_discharge", reading.tDischarge);
    appendTemp(buffer, sizeof(buffer), "t_expansion", reading.tExpansion);
    appendTemp(buffer, sizeof(buffer), "t_liquid", reading.tLiquid);
    const uint32_t now = millis();
    appendTemp(buffer, sizeof(buffer), "t_cond_in", remoteChannel(remoteLauhde, 0, now));
    appendTemp(buffer, sizeof(buffer), "t_cond_out", remoteChannel(remoteLauhde, 1, now));
    appendTemp(buffer, sizeof(buffer), "t_cond_3", remoteChannel(remoteLauhde, 2, now));
    appendTemp(buffer, sizeof(buffer), "t_cond_4", remoteChannel(remoteLauhde, 3, now));
    appendTemp(buffer, sizeof(buffer), "t_evap_in", remoteChannel(remoteKeruu, 0, now));
    appendTemp(buffer, sizeof(buffer), "t_evap_out", remoteChannel(remoteKeruu, 1, now));
    appendTemp(buffer, sizeof(buffer), "t_evap_3", remoteChannel(remoteKeruu, 2, now));
    appendTemp(buffer, sizeof(buffer), "t_evap_4", remoteChannel(remoteKeruu, 3, now));

    if (remotePower.receivedAt != 0 && (now - remotePower.receivedAt) <= R1_LORA_STALE_MS) {
        const R1LoraPower &pw = remotePower.data;
        const float p1 = (pw.valid & 0x01) ? (pw.p_dW[0] / 10000.0f) : 0.0f;
        const float p2 = (pw.valid & 0x02) ? (pw.p_dW[1] / 10000.0f) : 0.0f;
        const float p3 = (pw.valid & 0x04) ? (pw.p_dW[2] / 10000.0f) : 0.0f;
        const float pTot = p1 + p2 + p3;

        char pwrBuf[256];
        snprintf(pwrBuf, sizeof(pwrBuf),
                 ",\"p\":%.3f,\"tp\":%.3f,"
                 "\"p1\":%.3f,\"p2\":%.3f,\"p3\":%.3f,"
                 "\"u1\":%.1f,\"u2\":%.1f,\"u3\":%.1f,"
                 "\"i1\":%.2f,\"i2\":%.2f,\"i3\":%.2f,"
                 "\"pf1\":%.2f,\"pf2\":%.2f,\"pf3\":%.2f,"
                 "\"e\":%lu",
                 pTot, pTot, p1, p2, p3,
                 pw.u_dV[0] / 10.0f, pw.u_dV[1] / 10.0f, pw.u_dV[2] / 10.0f,
                 pw.i_cA[0] / 100.0f, pw.i_cA[1] / 100.0f, pw.i_cA[2] / 100.0f,
                 pw.pf_pct[0] / 100.0f, pw.pf_pct[1] / 100.0f, pw.pf_pct[2] / 100.0f,
                 static_cast<unsigned long>(pw.energy_Wh));
        strncat(buffer, pwrBuf, sizeof(buffer) - strlen(buffer) - 1);
    }

    strncat(buffer, "}", sizeof(buffer) - strlen(buffer) - 1);
    return String(buffer);
}

void connectWifi() {
    if (strlen(WIFI_SSID) == 0 || wifiConnected) return;
    Serial.printf("[R1-PAINE] WiFi-yhdistetaan: %s\n", WIFI_SSID);
    WiFi.mode(WIFI_STA);
    WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
    const uint32_t deadline = millis() + WIFI_CONNECT_TIMEOUT_MS;
    while (millis() < deadline && WiFi.status() != WL_CONNECTED) delay(250);
    wifiConnected = WiFi.status() == WL_CONNECTED;
    if (wifiConnected) {
        Serial.printf("[R1-PAINE] WiFi yhdistetty, IP: %s\n", WiFi.localIP().toString().c_str());
        updateOled(true, WiFi.localIP().toString().c_str());
    } else {
        Serial.println("[R1-PAINE] WiFi-yhdistys epaonnistui");
        updateOled(false, "");
    }
}

bool resolveTarget(IPAddress &target) {
    if (UDP_BROADCAST) {
        target = IPAddress(255, 255, 255, 255);
        return true;
    }
    if (strlen(UDP_TARGET_IP) == 0) return false;
    unsigned int octets[4] = {0, 0, 0, 0};
    if (sscanf(UDP_TARGET_IP, "%u.%u.%u.%u", &octets[0], &octets[1], &octets[2], &octets[3]) != 4) {
        return false;
    }
    target = IPAddress(octets[0], octets[1], octets[2], octets[3]);
    return true;
}

void openUdp() {
    if (udpOpen || !wifiConnected) return;
    udpOpen = udp.begin(UDP_LOCAL_PORT);
    if (!udpOpen) Serial.println("[R1-PAINE] UDP-portin avaus epaonnistui");
}

void sendTo(const IPAddress &target, uint16_t port, const String &payload) {
    if (!udpOpen) return;
    udp.beginPacket(target, port);
    udp.write(reinterpret_cast<const uint8_t *>(payload.c_str()), payload.length());
    udp.endPacket();
}

void publish(const Reading &reading) {
    if (!wifiConnected) return;
    openUdp();
    IPAddress target;
    if (!resolveTarget(target)) return;
    sendTo(target, UDP_TARGET_PORT, buildPayload(reading));
}

bool isZeroCommand(const char *body, uint32_t &stamp) {
    const char *cmd = strstr(body, "\"cmd\"");
    if (cmd == nullptr) return false;
    const char *zero = strstr(cmd, "zero");
    if (zero == nullptr || zero - cmd > 24) return false;
    if (strncmp(zero, "zero\"", 5) != 0) return false;
    stamp = 0;
    const char *marker = strstr(body, "\"t\"");
    if (marker != nullptr) {
        const char *colon = strchr(marker, ':');
        if (colon != nullptr) stamp = static_cast<uint32_t>(strtoul(colon + 1, nullptr, 10));
    }
    return true;
}

void replyZero(const IPAddress &ip, uint16_t port, bool ok, const Reading &reading) {
    char buffer[256];
    if (!ok) {
        snprintf(buffer, sizeof(buffer),
                 "{\"cmd\":\"zero\",\"ok\":0,\"err\":\"pressure\","
                 "\"fault_low\":%d,\"fault_high\":%d,\"fault_supply\":%d}",
                 (reading.low.fault || !reading.adcOk || !acceptsZero(reading.low.unclampedBar)) ? 1 : 0,
                 (reading.high.fault || !reading.adcOk || !acceptsZero(reading.high.unclampedBar)) ? 1 : 0,
                 (reading.supplyFault || !reading.adcOk) ? 1 : 0);
    } else {
        snprintf(buffer, sizeof(buffer),
                 "{\"cmd\":\"zero\",\"ok\":1,\"offset_low\":%.4f,\"offset_high\":%.4f,\"zero_at\":%lu}",
                 CAL_OFFSET_LOW_BAR + nvsOffsetLow,
                 CAL_OFFSET_HIGH_BAR + nvsOffsetHigh,
                 static_cast<unsigned long>(zeroAt));
    }
    sendTo(ip, port, String(buffer));
}

void handleZero(const IPAddress &ip, uint16_t port, uint32_t stamp) {
    Serial.println("[R1-PAINE] nollauspyynto");
    const Reading reading = averageFor(ZERO_AVERAGE_MS, 4);
    const bool lowBad = !reading.adcOk || reading.supplyFault || reading.low.fault ||
                        !acceptsZero(reading.low.unclampedBar);
    const bool highBad = !reading.adcOk || reading.supplyFault || reading.high.fault ||
                         !acceptsZero(reading.high.unclampedBar);
    if (lowBad || highBad) {
        Serial.printf("[R1-PAINE] nollaus hylatty low=%.3f high=%.3f\n",
                      reading.low.unclampedBar, reading.high.unclampedBar);
        replyZero(ip, port, false, reading);
        return;
    }
    storeOffsets(-reading.low.unclampedBar, -reading.high.unclampedBar, stamp);
    Serial.printf("[R1-PAINE] nollattu off=%.4f/%.4f t=%lu\n",
                  nvsOffsetLow, nvsOffsetHigh, static_cast<unsigned long>(zeroAt));
    replyZero(ip, port, true, reading);
    Reading follow = readPublishSample();
    readTemps(follow);
    publish(follow);
}

void pollCommands() {
    if (!udpOpen) return;
    const int size = udp.parsePacket();
    if (size <= 0) return;
    char body[192];
    int length = udp.read(body, sizeof(body) - 1);
    if (length <= 0) return;
    body[length] = '\0';
    while (udp.available()) udp.read();
    const IPAddress ip = udp.remoteIP();
    const uint16_t port = udp.remotePort();
    uint32_t stamp = 0;
    if (!isZeroCommand(body, stamp)) return;
    handleZero(ip, port, stamp);
}

}  // namespace

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.println("[R1-PAINE] kaynnistys");
    beginOled();
    loadOffsets();
    beginAdc();
    rtdSuction.begin(MAX31865_2WIRE);
    rtdDischarge.begin(MAX31865_2WIRE);
    rtdExpansion.begin(MAX31865_2WIRE);
    rtdLiquid.begin(MAX31865_2WIRE);
    beginRadio();
    connectWifi();
    lastWifiAttempt = millis();
    openUdp();
}

void loop() {
    const uint32_t now = millis();
    if (wifiConnected && WiFi.status() != WL_CONNECTED) {
        wifiConnected = false;
        udp.stop();
        udpOpen = false;
        Serial.println("[R1-PAINE] WiFi-yhteys katkesi");
        updateOled(false, "");
    }
    if (!wifiConnected && now - lastWifiAttempt >= WIFI_RECONNECT_INTERVAL_MS) {
        lastWifiAttempt = now;
        connectWifi();
        openUdp();
    }
    pollLora();
    pollCommands();
    maybeRetryAdc(now);
    if (now - lastPublish >= PUBLISH_INTERVAL_MS) {
        lastPublish = now;
        Reading reading = readPublishSample();
        if (!reading.adcOk) adcReady = false;
        readTemps(reading);
        publish(reading);
    }
    delay(10);
}
