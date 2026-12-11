#pragma once
// Ohjelmistovahtikoira: valvoja seuraa tehtavien elossa-laskureita. Puhdas C (host-testattu).
#include <stdbool.h>
#include <stdint.h>

#define WD_MAX 8
typedef struct {
    const char *name;        // lyhyt tunniste (UI / loki)
    uint32_t limit_ms;       // jos laskuri ei ole muuttunut tama aika -> vika
    bool armed;              // vain viritetty kohde tarkistetaan
    uint32_t last_count;
    uint32_t last_change_ms;
} wd_item_t;
typedef struct { wd_item_t it[WD_MAX]; int n; } wd_t;

void wd_init(wd_t *w);
int wd_add(wd_t *w, const char *name, uint32_t limit_ms, bool armed, uint32_t now_ms);   // palauttaa indeksin
void wd_arm(wd_t *w, int idx, bool armed, uint32_t now_ms);   // viritys nollaa ajastimen
// ilmoita kohteen elossa-laskurin nykyarvo (kutsutaan valvojan kierrolla)
void wd_note(wd_t *w, int idx, uint32_t count, uint32_t now_ms);
// ensimmainen kohde jonka aikaraja on ylittynyt, tai -1
int wd_expired(const wd_t *w, uint32_t now_ms);
