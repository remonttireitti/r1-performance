#include "pzem004t.h"

#include <Arduino.h>

#include "config.h"

namespace {

// Modbus RTU -viestin rakenne:
//   [osoite][funktio][aloitusrekisteri hi][aloitusrekisteri lo][rekisterimäärä][CRC lo][CRC hi]
constexpr uint8_t READ_INPUT_REGISTERS = 0x04;
constexpr uint16_t REG_START = 0x0000;
constexpr uint8_t REG_COUNT = 10;
constexpr uint8_t FRAME_LENGTH = 8;

constexpr uint8_t RESPONSE_HEADER = 3;              // [addr][func][byteCount]
constexpr uint8_t RESPONSE_DATA = REG_COUNT * 2;    // 20 tavua
constexpr uint8_t RESPONSE_LENGTH = RESPONSE_HEADER + RESPONSE_DATA + 2;  // 25

HardwareSerial &pzemSerial() {
    static HardwareSerial serial(PZEM_UART_NUM);
    return serial;
}

/** Yhdistää kaksi 16 bittistä rekisteriä: matala ensin (PZEM-004T v3.0). */
uint32_t combineWords(uint16_t low, uint16_t high) {
    return (static_cast<uint32_t>(high) << 16) | low;
}

/**
 * Lähettää pyynnön ja odottaa vastausta.
 *
 * @return true, jos saatiin odotettu määrä tavuja
 */
bool transact(uint8_t address, uint8_t *response, uint8_t expectedLength) {
    uint8_t request[FRAME_LENGTH];
    request[0] = address;
    request[1] = READ_INPUT_REGISTERS;
    request[2] = (uint8_t)(REG_START >> 8);
    request[3] = (uint8_t)(REG_START & 0xFF);
    request[4] = 0x00;
    request[5] = REG_COUNT;
    const uint16_t crc = Pzem004t::crc16(request, 6);
    request[6] = (uint8_t)(crc & 0xFF);   // CRC matala ensin
    request[7] = (uint8_t)(crc >> 8);

    // RS485: kytke lähetys päälle.
    digitalWrite(PZEM_DE_PIN, HIGH);
    pzemSerial().write(request, FRAME_LENGTH);
    pzemSerial().flush();
    // Anna UART lähettää kaikki bitit ulos ennen kuin käännätään vastaanottoon.
    delay(2);
    digitalWrite(PZEM_DE_PIN, LOW);

    const uint32_t deadline = millis() + PZEM_SERIAL_TIMEOUT_MS;
    uint8_t index = 0;
    while (millis() < deadline) {
        while (pzemSerial().available() > 0) {
            const uint8_t byte = pzemSerial().read();
            if (index < expectedLength) {
                response[index++] = byte;
            }
            if (index >= expectedLength) {
                return true;
            }
        }
        delay(1);
    }
    return index >= expectedLength;
}

} // namespace

uint16_t Pzem004t::crc16(const uint8_t *data, uint8_t length) {
    uint16_t crc = 0xFFFF;
    for (uint8_t i = 0; i < length; i++) {
        crc ^= data[i];
        for (uint8_t bit = 0; bit < 8; bit++) {
            if (crc & 0x0001) {
                crc = (crc >> 1) ^ 0xA001;
            } else {
                crc >>= 1;
            }
        }
    }
    return crc;
}

Pzem004t::Reading Pzem004t::read(uint8_t address) {
    Reading reading;
    uint8_t response[RESPONSE_LENGTH];

    // Tyhjennä puskuri, jotta vanha data ei sotke lukua.
    while (pzemSerial().available() > 0) {
        pzemSerial().read();
    }

    if (!transact(address, response, RESPONSE_LENGTH)) {
        return reading;
    }

    // Tarkista osoite, funktiokoodi ja tavumäärä.
    if (response[0] != address || response[1] != READ_INPUT_REGISTERS ||
        response[2] != RESPONSE_DATA) {
        return reading;
    }

    // Tarkista CRC.
    const uint16_t received = static_cast<uint16_t>(response[RESPONSE_LENGTH - 2]) |
                              (static_cast<uint16_t>(response[RESPONSE_LENGTH - 1]) << 8);
    const uint16_t expected = crc16(response, RESPONSE_LENGTH - 2);
    if (received != expected) {
        return reading;
    }

    const uint8_t *reg = &response[RESPONSE_HEADER];

    reading.voltage = static_cast<float>(combineWords(reg[0], reg[1])) / 10.0f;
    reading.current = static_cast<float>(combineWords(reg[2], reg[3])) / 100.0f;

    // Teho: rekisterit 0x0002-0x0003 (32 bittiä, matala ensin).
    reading.power = static_cast<float>(
        combineWords(combineWords(reg[4], reg[5]), combineWords(reg[6], reg[7]))) / 10.0f;

    // Energia: rekisterit 0x0004-0x0005 (32 bittiä, matala ensin).
    reading.energy = static_cast<float>(
        combineWords(combineWords(reg[8], reg[9]), combineWords(reg[10], reg[11])));

    // Taajuus: rekisteri 0x0006.
    reading.frequency = static_cast<float>(combineWords(reg[12], reg[13])) / 10.0f;

    // Tehokerroin: rekisteri 0x0007.
    reading.powerFactor = static_cast<float>(combineWords(reg[14], reg[15])) / 100.0f;

    // Hälytys: rekisteri 0x0008 (0xFFFF = hälytys pois).
    reading.alarm = static_cast<uint16_t>(combineWords(reg[16], reg[17]));

    reading.valid = true;
    return reading;
}
