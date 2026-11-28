#ifndef R1_LORA_H
#define R1_LORA_H

#include <stdint.h>

/*
 * Kompakti LoRa-paketti etäsolmulta (Heltec Wireless Stick Lite V3)
 * pääyksikölle (Heltec WiFi LoRa 32 V4). Molemmat päät käyttävät samaa
 * määrittelyä.
 *
 * Taajuus 869,525 MHz on EU 869,4–869,65 MHz -kaista (10 % työjakso).
 * SF10 / 125 kHz / CR 4/5 / 11 tavua on ilmassa noin 289 ms, lähetys 5 s
 * välein: työjakso noin 5,8 % (raja 10 %). SF10 antaa pidemmän kantaman
 * kuin SF7 (noin 41 ms).
 */

#define R1_LORA_MAGIC 0xD1

#define R1_LORA_NODE_LAUHDE 1
#define R1_LORA_NODE_KERUU 2

#define R1_LORA_FREQ_MHZ 869.525f
#define R1_LORA_BW_KHZ 125.0f
#define R1_LORA_SF 10
#define R1_LORA_CR 5
#define R1_LORA_SYNC 0x12
#define R1_LORA_PREAMBLE 8

#define R1_LORA_POWER_NODE_DBM 22  // SX1262 maksimi
#define R1_LORA_POWER_MASTER_DBM 10

#define R1_LORA_SEND_INTERVAL_MS 5000
#define R1_LORA_STALE_MS 30000

#define R1_LORA_CHANNELS 4

// SX1262, sama kytkentä V4:llä ja Stick Lite V3:lla.
#define R1_LORA_CS_PIN 8
#define R1_LORA_SCK_PIN 9
#define R1_LORA_MOSI_PIN 10
#define R1_LORA_MISO_PIN 11
#define R1_LORA_RST_PIN 12
#define R1_LORA_BUSY_PIN 13
#define R1_LORA_DIO1_PIN 14

struct R1LoraTemps {
    uint8_t magic;
    uint8_t node;
    uint8_t valid;
    int16_t t_cC[R1_LORA_CHANNELS];
} __attribute__((packed));

#endif
