#pragma once
// Heltec-OTA:n kehysten muodostus (puhdas C, host-testattu Heltecin ota_logic.h:ta vastaan). Muoto: ../../PROTOCOL.md (OTA-osio)
#include <stddef.h>
#include <stdint.h>
uint32_t ota_crc32(const uint8_t *d, size_t n);            // IEEE 802.3 (zlib.crc32)
size_t ota_b64(const uint8_t *d, size_t n, char *out);     // out >= 4*((n+2)/3)+1
// {"cmd":"ota_data","seq":N,"crc":"%08x","d":"<b64>"} (ilman \n). Palauttaa pituuden, 0 jos ei mahdu.
size_t ota_frame_data(char *out, size_t cap, uint32_t seq, const uint8_t *d, size_t n);
// {"cmd":"ota_begin","size":N,"sha256":"hex","chunk":C}
size_t ota_frame_begin(char *out, size_t cap, uint32_t size, const char *sha_hex, uint32_t chunk);
