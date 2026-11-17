#ifndef ADS1015_H
#define ADS1015_H

#include <Arduino.h>

/**
 * ADS1015, 12-bittinen, yksipäinen luku.
 *
 * PGA on ±4,096 V. Tulos on nastojen jännite voltteina, ei jaettu
 * takaisin lähdejännitteeksi.
 */
class Ads1015 {
public:
    bool begin(uint8_t address, int sda, int scl);
    /**
     * Yksi muunnos.
     *
     * @param channel 0..3 (A0..A3 maata vasten)
     * @param volts tulos voltteina
     * @return false, jos I2C ei vastaa
     */
    bool readVolts(uint8_t channel, float &volts);

private:
    uint8_t address = 0x48;
    bool writeConfig(uint16_t config);
    bool readConversion(int16_t &raw);
};

#endif
