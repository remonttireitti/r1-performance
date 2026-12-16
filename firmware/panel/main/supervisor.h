#pragma once
// Valvoja: ohjelmistovahtikoira + resetin syyn kirjaus. Task-WDT (laitteisto) on lisaksi LVGL-, UART- ja valvojatehtavilla.
#include <stdbool.h>
#include <stdint.h>
#include "rr_logic.h"

void supervisor_init(void);                  // kutsu aikaisin app_mainissa (lukee resetin syyn)
void sv_beat_ui(void);                       // LVGL-ajastin (LVGL-tehtavasta)
uint32_t sv_ui_beats(void);                  // UI-ajastimen tikit (250 ms) kaynnistyksesta
void sv_beat_net(void);                      // pilvitehtava (jokaisen kierroksen / pyynnon valissa)
void sv_beat_ota(void);                      // OTA-lataus
void sv_ota_active(bool on);                 // viritetaan vain OTA:n ajaksi
void sv_ui_ready(void);                      // UI rakennettu -> UI-vahti viritetaan
rr_t sv_boot_reason(void);                   // edellisen kaynnistyksen syy (esp + oma merkinta)
int sv_wdt_resets(void);                     // vikaresetit yhteensa (NVS)
int sv_boot_count(void);                     // kaynnistykset yhteensa (NVS, 0.1.15)                     // vikaresetit yhteensa (NVS)
void sv_restart(rr_t why);                   // kirjaa syyn RTC:hen ja kaynnistaa uudelleen
uint32_t sv_uptime_s(void);
