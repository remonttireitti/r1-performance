#pragma once
// Heltec-UART: lukija-tehtava, tuoreen telemetrian tilannekuva, ping, automaattinen uudelleenyhteys.
#include <stdint.h>
#include <stddef.h>
#include <stdbool.h>
#include "proto.h"
#include "link_logic.h"

void heltec_init(void);
// Kopioi viimeisin telemetria. raw = sellaisenaan, shown = vanhentuneet arvot tyhjennetty. Palauttaa linkin tilan.
link_state_t heltec_snapshot(heltec_t *raw, heltec_t *shown, uint32_t *age_ms);
uint32_t heltec_beat(void);                  // elossa-laskuri (valvoja)
typedef struct { uint32_t lines, bad, skipped, dropped, restarts, resyncs, uart_errs, bytes; } heltec_stats_t;
void heltec_stats(heltec_stats_t *s);
void heltec_send_zero(void);                 // paineanturien nollaus (paneeli antaa unix-ajan); EI kaytossa UI:ssa v0.1

// --- Heltecin OTA-siirtoa varten (heltec_ota.c) ---
// Hook saa jokaisen Heltecin OTA-vastausrivin ({"cmd":"ota_..."}) lukijatehtavasta (ei saa blokata). NULL = pois.
typedef void (*heltec_ota_hook_t)(const char *line, size_t len);
void heltec_set_ota_hook(heltec_ota_hook_t cb);
int heltec_write_line(const char *line, size_t len);   // kirjoittaa UART:iin (lisaa \n); 0 = ok, -1 = UART ei auki / ei mahdu
void heltec_hold_ping(bool on);                        // OTA:n ajaksi: ei ping-rivejä
