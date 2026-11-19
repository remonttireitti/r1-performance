#ifndef PRESSURE_CONFIG_H
#define PRESSURE_CONFIG_H

/*
 * R1 Mittari - ESP32 + ADS1015 -paineanturit.
 *
 * Kaksi Carel SPKT00B6P0 -lähetintä (0-45 bar gauge, 5 V, lähtö 0,5-4,5 V).
 * Lähtö ja syöttö jaetaan 10 kΩ / 20 kΩ (2/3) ennen ADS1015:tä.
 *
 * Muokkaa nämä ennen flashausta. Nollaus tehdään tabletilta, ei käynnistyksessä.
 */

// ---------------------------------------------------------------------------
// WiFi + UDP
// ---------------------------------------------------------------------------

// Tyhjä SSID ohittaa WiFin. Muuten sama tapa kuin mittasalkussa.
#define WIFI_SSID ""
#define WIFI_PASSWORD ""

// Tabletin osoite, kun UDP_BROADCAST on 0.
#define UDP_TARGET_IP "192.168.4.2"

// Tabletti kuuntelee tätä porttia. Sama kuin PZEM-mittasalkku.
#define UDP_TARGET_PORT 47811

// Tästä portista lähtevät paketit, ja tähän tabletti lähettää nollauskomennon.
#define UDP_LOCAL_PORT 47812

// 0 = vain UDP_TARGET_IP, 1 = 255.255.255.255
#define UDP_BROADCAST 0

#define WIFI_RECONNECT_INTERVAL_MS 15000
#define WIFI_CONNECT_TIMEOUT_MS 12000

// ---------------------------------------------------------------------------
// I2C / ADS1015
// ---------------------------------------------------------------------------

// ESP32:n oletus-I2C. ADS1015 saa 3,3 V, ADDR maahan -> osoite 0x48.
#define I2C_SDA_PIN 21
#define I2C_SCL_PIN 22
#define ADS1015_ADDRESS 0x48

// PGA ±4,096 V. 12-bittinen muunnos.
#define ADS1015_PGA_4V096 0x0200

// Kanavarooleja voi vaihtaa ilman kytkennän uudelleenkirjoitusta.
// 0 = A0, 1 = A1, 2 = A2, 3 = A3 (yksipäinen, GND-referenssi).
#define CH_LOW 0
#define CH_HIGH 1
#define CH_SUPPLY 2

// ---------------------------------------------------------------------------
// Lähetin ja jako
// ---------------------------------------------------------------------------

// Carel SPKT00B6P0: 0 bar = 10 % syötöstä, 45 bar = 90 % syötöstä.
#define PRESSURE_RANGE_BAR 45.0f
#define RATIO_AT_ZERO 0.10f
#define RATIO_SPAN 0.80f

// 10 kΩ lähteestä ADC-nastaan, 20 kΩ nastasta maahan -> ADC näkee 2/3.
#define DIVIDER_TOP_OHM 10000.0f
#define DIVIDER_BOTTOM_OHM 20000.0f

// Tehdaskorjaus (bar), lisätään NVS-nollauksen päälle. Oletus 0.
#define CAL_OFFSET_LOW_BAR 0.0f
#define CAL_OFFSET_HIGH_BAR 0.0f

// Vika: suhde irti/oikosulku, tai syöttö ei ole 4,5-5,5 V.
#define FAULT_RATIO_MIN 0.05f
#define FAULT_RATIO_MAX 0.95f
#define SUPPLY_MIN_V 4.5f
#define SUPPLY_MAX_V 5.5f

// Näytettävä paine rajataan. Nollauksen tarkistus tehdään ennen rajausta.
#define CLAMP_MIN_BAR -1.0f
#define CLAMP_MAX_BAR 50.0f

// Nollaus hylätään, jos korjaamaton lukema on kauempana kuin tämä 0 barista.
#define ZERO_ACCEPT_BAR 0.5f

// ---------------------------------------------------------------------------
// Näytteenotto
// ---------------------------------------------------------------------------

// Noin kerran sekunnissa. Usea muunnos keskiarvoistetaan ennen lähetystä.
#define PUBLISH_INTERVAL_MS 1000
#define ADC_SAMPLES 8

// Nollaus keskiarvoistaa noin kaksi sekuntia.
#define ZERO_AVERAGE_MS 2000

// ---------------------------------------------------------------------------
// SPI / MAX31865 (PT1000, 2-johtiminen)
// ---------------------------------------------------------------------------

// ESP32:n oletus-VSPI. I2C (GPIO21/22) jää ennalleen.
#define SPI_SCK_PIN 18
#define SPI_MISO_PIN 19
#define SPI_MOSI_PIN 23

// CS-nastat: imu, kuumakaasu, paisuntaventtiilin jälkeen, nesteputki.
#define CS_SUCTION_PIN 5
#define CS_DISCHARGE_PIN 17
#define CS_EXPANSION_PIN 16
#define CS_LIQUID_PIN 4

// PT1000-moduuli, jossa referenssivastus on 4300 Ω (ei 430 Ω).
#define RTD_NOMINAL_OHM 1000.0f
#define RTD_REF_OHM 4300.0f

// Selvästi epäkelpo lukema (anturi irti tai SPI tyhjä) hylätään. 0 °C on kelvollinen.
#define RTD_MIN_C -80.0f
#define RTD_MAX_C 200.0f

#endif
