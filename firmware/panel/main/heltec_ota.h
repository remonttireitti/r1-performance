#pragma once
// Heltecin firmware-paivitys paneelin kautta: manifestin "heltec"-kentta -> lataus PSRAMiin -> SHA-256/allekirjoitus -> UART-siirto (ks. PROTOCOL.md, OTA-osio).
#include <stdbool.h>
#include <stdint.h>
typedef enum { HOTA_IDLE = 0, HOTA_CHECKING, HOTA_AVAILABLE, HOTA_UPTODATE, HOTA_DOWNLOADING, HOTA_SENDING, HOTA_DONE, HOTA_ERROR } hota_phase_t;
typedef struct { hota_phase_t phase; int pct; char msg[140]; char current[24]; char available[24]; char notes[160]; } hota_status_t;
void hota_init(void);
void hota_check(void);       // vain jos Heltec-yhteys OK (fw-versio tiedossa) ja Wi-Fi
void hota_install(void);     // vain jos phase == HOTA_AVAILABLE
void hota_status(hota_status_t *s);
uint32_t hota_beat(void);
bool hota_busy(void);        // UART:ia kayttaa OTA: heltec.c ei saa tulkita rivit/komentoja samaan aikaan (ks. heltec_ota_rx)
