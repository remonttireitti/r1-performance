#ifndef PZEM004T_H
#define PZEM004T_H

#include <Arduino.h>

/**
 * PZEM-004T v3.0 -moduulin Modbus RTU -lukija.
 *
 * PZEM-004T v3.0 toimii Modbus RTU -slave-tilassa. Rekisterit luetaan
 * funktiokoodilla 0x04 (Read Input Registers) aloitusrekisteristä 0x0000,
 * 10 rekisteriä:
 *
 *   0x0000  jännite        0,1 V       (1 rekisteri)
 *   0x0001  virta          0,01 A      (1 rekisteri)
 *   0x0002  pätöteho       0,1 W       (2 rekisteriä, matala ensin)
 *   0x0004  energiamäärä   1 Wh        (2 rekisteriä, matala ensin)
 *   0x0006  taajuus        0,1 Hz      (1 rekisteri)
 *   0x0007  tehokerroin    0,01        (1 rekisteri)
 *   0x0008  hälytys        0xFFFF = ei (1 rekisteri)
 *
 * Vastaus on 3 tavua otsikkoa ([addr][func][byteCount]) + 20 tavua dataa +
 * 2 tavua CRC = 25 tavua.
 */
class Pzem004t {
public:
    struct Reading {
        bool valid = false;
        float voltage = 0.0f;      // V
        float current = 0.0f;      // A
        float power = 0.0f;        // W (pätöteho)
        float energy = 0.0f;       // Wh
        float frequency = 0.0f;    // Hz
        float powerFactor = 0.0f;  // cos φ
        uint16_t alarm = 0xFFFF;
    };

    /**
     * Lukee yhden moduulin rekisterit.
     *
     * @param address Modbus-osoite (0xA0, 0xA1, ...)
     * @return lukema; valid == false, jos luku epäonnistui tai CRC oli väärä
     */
    static Reading read(uint8_t address);

    /**
     * CRC-16 (Modbus): polynomi 0xA001, alku 0xFFFF.
     */
    static uint16_t crc16(const uint8_t *data, uint8_t length);
};

#endif // PZEM004T_H
