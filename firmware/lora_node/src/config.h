#ifndef LORA_NODE_CONFIG_H
#define LORA_NODE_CONFIG_H

/*
 * R1 Mittari – Heltec Wireless Stick Lite V3 etäsolmu.
 *
 * Enintään neljä 2-johtimista PT1000-anturia MAX31865-moduuleilla.
 * Oletus on kaksi kanavaa: väliaine sisään (CS1) ja ulos (CS2).
 * Solmun tunnus tulee käännösflagista NODE_ID (1=lauhde, 2=keruu).
 */

#ifndef NODE_ID
#define NODE_ID 1
#endif

#ifndef NODE_NAME
#define NODE_NAME "lauhde"
#endif

#ifndef NODE_CHANNELS
#define NODE_CHANNELS 2
#endif

// MAX31865 ohjelmisto-SPI, LoRan laitteisto-SPI (GPIO8–11) jää vapaaksi.
#define RTD_SCK_PIN 33
#define RTD_MISO_PIN 34
#define RTD_MOSI_PIN 26

#define CS_1_PIN 4
#define CS_2_PIN 5
#define CS_3_PIN 6
#define CS_4_PIN 7

#define RTD_NOMINAL_OHM 1000.0f
#define RTD_REF_OHM 4300.0f

#define RTD_MIN_C -80.0f
#define RTD_MAX_C 200.0f

#endif
