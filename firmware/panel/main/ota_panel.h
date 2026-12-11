#pragma once
// Manifest-pohjainen OTA (kuten Androidin manifest.json): haku -> allekirjoitus (ECDSA P-256) -> lataus PSRAMiin -> SHA-256 -> kirjoitus.
// Manifest (JSON): {"versionName","publishedAt","notes","variants":{"LCDv1-P4rev1":{"binUrl","sizeBytes","sha256","sig"}}}
// Allekirjoitettu viesti: "r1pnl1|<variantti>|<versio>|<koko>|<sha256hex>" (tools/ota_sign.py). Palautus: bootloader-rollback + merkinta vasta kun UI/UART elavat.
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

typedef enum { OTAP_IDLE = 0, OTAP_CHECKING, OTAP_AVAILABLE, OTAP_UPTODATE, OTAP_DOWNLOADING, OTAP_VERIFYING, OTAP_WRITING, OTAP_REBOOT, OTAP_ERROR } otap_phase_t;
typedef struct {
    otap_phase_t phase; int pct;
    char msg[140], new_version[24], notes[240], current[24], variant[20], slot[12];
    bool pending_verify;
} otap_status_t;

void otap_init(void);                   // kaynnistyksessa: kirjaa osion tilan, kaynnistaa "valid"-tehtavan
void otap_check(void);                  // taustalla; tulos otap_status()
void otap_install(void);                // vain jos phase == OTAP_AVAILABLE
void otap_status(otap_status_t *s);
void otap_get_url(char *out, size_t n);
int otap_set_url(const char *url);      // "" = oletus; 0 ok, -1 ei https, -2 pitka
uint32_t otap_beat(void);
// Puhdas apu (host-testattu): -1/0/1 numeerinen versiovertailu "0.1.10" > "0.1.9"
int otap_version_cmp(const char *a, const char *b);
// Puhdas apu: ratkaise suhteellinen osoite manifestin osoitteen suhteen. out = https://host/polku
int otap_resolve_url(const char *manifest_url, const char *ref, char *out, size_t n);
