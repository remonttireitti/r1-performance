#pragma once
// Heltec-yhteyden ja LoRa-sahkomittarin tilalogiikka (puhdas C, host-testattu).
#include <stdbool.h>
#include <stdint.h>
#include "proto.h"

#define LINK_SLOW_MS 5000      // PROTOCOL.md: >5 s -> "ei vastaa"
#define LINK_LOST_MS 10000     // Ennin vaatimus: >10 s -> "Heltec: ei dataa", arvot tyhjennetaan
typedef enum { LINK_NEVER = 0, LINK_OK, LINK_SLOW, LINK_LOST } link_state_t;
// have = ainakin yksi kelvollinen rivi saatu; ika = now - last_rx (etumerkiton, kestaa kellon kaantymisen)
link_state_t link_state(bool have, uint32_t now_ms, uint32_t last_rx_ms);
const char *link_text(link_state_t s);

#define LINK_ALARM_GRACE_MS 5000   // LINK_NEVER: ei punaista halytyysta ensimmaiset 5 s (ensimmainen rivi ehtii tulla)
const char *link_alarm_text(void); // "Heltec ei vastaa"
bool link_show_alarm(link_state_t s, uint32_t uptime_ms);  // punainen halytys (NEVER karenssin jalkeen, SLOW, LOST)

#define PW_OLD_MS 15000     // LoRa-paketti 5 s valein; yli 15 s (3 pakettia) = vanha luku (Heltec nollaa itse 30 s jalkeen)
typedef enum { PWS_UNKNOWN = 0, PWS_OK, PWS_OLD, PWS_FAIL } pw_state_t;
// OK vain jos Heltec-yhteys OK, pw-olio olemassa, ok=true (>=1 virrallinen vaihe) ja LoRa-paketin ika < PW_OLD_MS
pw_state_t pw_state(const heltec_t *h, link_state_t link);
const char *pw_text(pw_state_t s);

// Tuoreet arvot UI:lle: LOST/NEVER -> kaikki NA (ei nayteta vanhaa arvoa tuoreena)
void link_mask_stale(const heltec_t *in, link_state_t link, heltec_t *out);

// Anturien laatu: montako 14:sta antureista (4 PT1000 + 8 LoRa + 2 paine) on luettavissa
int heltec_value_count(const heltec_t *h);

// Painelähetin: irti (~0 V, 22 kΩ alasveto) vs todellinen vika tai huono syöttö.
// Carel on ratiometrinen (0 bar = 10 %, 45 bar = 90 %). "Noin 0,5 V" ja "noin 4,6 V" ovat
// arvot 5 V:n syötöllä; kynnykset skaalataan v_supplylla (muuten 0 bar hälyttää kun syöttö < 5 V).
#define PRES_OPEN_V 0.20f
#define PRES_LOW_V  0.50f   // @ 5 V (== 10 % syötöstä)
#define PRES_HIGH_V 4.60f   // @ 5 V
#define PRES_V_SLACK 0.05f  // 0 bar ei saa värähdellä kynnyksellä
typedef enum { PRES_OK = 0, PRES_OPEN, PRES_FAULT, PRES_SUPPLY, PRES_UNKNOWN } pres_st_t;
pres_st_t pressure_state(int fault, int fault_supply, float ratio, float v_supply);
const char *pressure_text(pres_st_t s);


// Syottovian halytys hystereesilla (0.1.15): halytys vasta kun syoton keskiarvo on alle 4,0 V noin 3 s ajan,
// poistuu kun keskiarvo on yli 4,1 V. Yli 5,5 V on heti syottovika (kuten ennen).
#define SUPPLY_ALARM_LOW_V 4.0f
#define SUPPLY_ALARM_CLEAR_V 4.1f
#define SUPPLY_ALARM_HIGH_V 5.5f
#define SUPPLY_ALARM_DELAY_MS 3000
#define SUPPLY_AVG_MS 1000
typedef struct {
    bool alarm;
    bool low_timing;
    uint32_t low_since_ms;
    float avg;
    bool have_avg;
    uint32_t last_ms;
    bool seen;
} supply_filter_t;
void supply_filter_init(supply_filter_t *f);
// Uusi syottolukema (kutsutaan jokaisesta Heltec-telemetriasta). Palauttaa halytyksen tilan.
bool supply_filter_update(supply_filter_t *f, float v_supply, uint32_t now_ms);
// Vastaanotettu telemetria: paivittaa yhteisen suodattimen ja palauttaa paineet suhteesta, jos Heltec nollasi ne
// vain oman 4,2 V:n syottorajansa takia eika paneelin halytys ole paalla.
void supply_filter_apply(heltec_t *h, uint32_t now_ms);
bool supply_alarm_active(void);
float supply_recover_bar(float ratio, float offset);
