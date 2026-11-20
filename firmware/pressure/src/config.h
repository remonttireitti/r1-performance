#ifndef PRESSURE_CONFIG_H
#define PRESSURE_CONFIG_H

/*
 * R1 Mittari – Heltec WiFi LoRa 32 V4 (ESP32-S3) pääyksikkö.
 *
 * Kaksi Carel SPKT00B6P0 -lähetintä (0-45 bar gauge, 5 V, lähtö 0,5-4,5 V)
 * ADS1015:llä ja neljä 2-johtimista PT1000-anturia MAX31865-moduuleilla.
 * LoRa 868 MHz vastaanottaa etäsolmujen (keruu, lauhde) lämpötilat.
 *
 * Muokkaa WiFi ennen flashausta. Nollaus tehdään tabletilta, ei käynnistyksessä.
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
#define UDP_BROADCAST 1

#define WIFI_RECONNECT_INTERVAL_MS 15000
#define WIFI_CONNECT_TIMEOUT_MS 12000

// ---------------------------------------------------------------------------
// I2C / ADS1015
// ---------------------------------------------------------------------------

// Oma I2C-väylä, ei OLED:n GPIO17/18. ADS1015 3,3 V, ADDR maahan -> 0x48.
#define I2C_SDA_PIN 4
#define I2C_SCL_PIN 6
#define ADS1015_ADDRESS 0x48

// PGA ±4,096 V. 12-bittinen muunnos.
#define ADS1015_PGA_4V096 0x0200

// ---------------------------------------------------------------------------
// OLED (sisäinen 0,96" SSD1315, SSD1306-yhteensopiva), toinen I2C-väylä
// ---------------------------------------------------------------------------
// V4-datasheet: SDA GPIO17, SCL GPIO18, RST GPIO21, Vext_Ctrl GPIO36.
// GPIO36 LOW kytkee Vext-kiskon (3,3 V) päälle. Ei sama väylä kuin ADS1015.
#define OLED_SDA_PIN 17
#define OLED_SCL_PIN 18
#define OLED_RST_PIN 21
#define OLED_VEXT_PIN 36
#define OLED_I2C_ADDRESS 0x3C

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
#define SUPPLY_MIN_V 4.2f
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
// MAX31865 (PT1000, 2-johtiminen) – erillinen SPI, ei LoRan GPIO8–11.
// Ohjelmisto-SPI, jotta laitteisto-SPI jää SX1262:lle.
// ---------------------------------------------------------------------------

#define RTD_SCK_PIN 33
#define RTD_MISO_PIN 34
// J3 nasta 9 (USB-päästä 9.). Ei GPIO26: S3R2:n paketinsisäinen PSRAM CS.
#define RTD_MOSI_PIN 40

// CS-nastat: imu, kuumakaasu, paisuntaventtiilin jälkeen, nesteputki.
// GPIO38/39/40 ovat GNSS-liittimessä; GNSS-moduulia ei käytetä.
#define CS_SUCTION_PIN 47
#define CS_DISCHARGE_PIN 48
#define CS_EXPANSION_PIN 38
#define CS_LIQUID_PIN 39

// V4.3 FEM: LDO ja piiri päälle, CTX matalalla = vastaanoton LNA.
#define FEM_LDO_PIN 7
#define FEM_CSD_PIN 2
#define FEM_CTX_PIN 5

// PT1000-moduuli, jossa referenssivastus on 4300 Ω (ei 430 Ω).
#define RTD_NOMINAL_OHM 1000.0f
#define RTD_REF_OHM 4300.0f
// Kalibrointi Testo 115i -vertailuun (2026-11-20, samassa vedessä): +1,3 °C kaikille PT1000-kanaville.
#define RTD_OFFSET_C 1.3f

// Selvästi epäkelpo lukema (anturi irti tai SPI tyhjä) hylätään. 0 °C on kelvollinen.
#define RTD_MIN_C -80.0f
#define RTD_MAX_C 200.0f

#endif
