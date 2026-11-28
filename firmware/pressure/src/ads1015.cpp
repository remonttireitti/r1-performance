#include "ads1015.h"

#include <Wire.h>

#include "config.h"

namespace {

constexpr uint8_t REG_CONVERSION = 0x00;
constexpr uint8_t REG_CONFIG = 0x01;

// Yksipäinen MUX: 0b100 + kanava.
constexpr uint16_t MUX_SINGLE_0 = 0x4000;

// Käynnistä kertamuunnos, ±4,096 V, single-shot, 1600 SPS, komparaattori pois.
constexpr uint16_t CONFIG_BASE =
    0x8000 | ADS1015_PGA_4V096 | 0x0100 | 0x0080 | 0x0003;

}  // namespace

bool Ads1015::begin(uint8_t i2cAddress, int sda, int scl) {
    address = i2cAddress;
    Wire.end();
    if (!Wire.begin(sda, scl)) return false;
    // Varmista, että ADS1015 vastaa. Pelkkä väylän avaus ei riitä.
    Wire.beginTransmission(address);
    return Wire.endTransmission() == 0;
}

bool Ads1015::readVolts(uint8_t channel, float &volts) {
    if (channel > 3) return false;
    const uint16_t config = CONFIG_BASE | (MUX_SINGLE_0 + (static_cast<uint16_t>(channel) << 12));
    if (!writeConfig(config)) return false;
    // 1600 SPS -> muunnos noin 0,7 ms. Pieni varamarginaali.
    delay(2);
    int16_t raw = 0;
    if (!readConversion(raw)) return false;
    // 12 bittiä on tasattu vasemmalle 16-bittiseen rekisteriin.
    volts = static_cast<float>(raw) * (4.096f / 32768.0f);
    return true;
}

bool Ads1015::writeConfig(uint16_t config) {
    Wire.beginTransmission(address);
    Wire.write(REG_CONFIG);
    Wire.write(static_cast<uint8_t>(config >> 8));
    Wire.write(static_cast<uint8_t>(config & 0xFF));
    return Wire.endTransmission() == 0;
}

bool Ads1015::readConversion(int16_t &raw) {
    Wire.beginTransmission(address);
    Wire.write(REG_CONVERSION);
    if (Wire.endTransmission() != 0) return false;
    if (Wire.requestFrom(static_cast<int>(address), 2) != 2) return false;
    const int hi = Wire.read();
    const int lo = Wire.read();
    if (hi < 0 || lo < 0) return false;
    raw = static_cast<int16_t>((hi << 8) | lo);
    return true;
}
