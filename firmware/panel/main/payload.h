#pragma once
// Heltecin raakadata -> bc-smartappin ingest-payload. 0.1.18: anturit raakana raw_t1_c..raw_t8_c, raw_p1_bar, raw_p2_bar;
// tyypitetyt avaimet (p_low_barg, t_suction_c, evap_*, cond_*) tayttaa pilvi projektin laitetyypin mukaan. Puhdas C, host-testattu.
#include <stddef.h>
#include <stdbool.h>
#include <stdint.h>
#include "proto.h"

typedef struct {
    bool heating;          // kayttotila (Asetukset): lammitys
    bool el_separate;      // sahkokanavat: false = yksi kuluttaja (oletus), true = erilliset kanavat
    uint8_t el_cop_mask;   // erilliset kanavat: bit0=L1..bit2=L3 mukana COP-tehossa
    // 0.1.15: paneelin kaynnistystiedot pilveen (numerot, koska ingest hyvaksyy vain lukuja ja null)
    bool panel_info;       // true = lisaa reset_reason, uptime_s, boot_count, fault_resets
    int reset_reason;      // rr_t (sama kuin Asetukset -> Tiedot -> Edellinen kaynnistys)
    uint32_t uptime_s;
    int boot_count;
    int fault_resets;   // erilliset kanavat: bit0=L1..bit2=L3 mukana COP-tehossa
} payload_cfg_t;

// Kirjoittaa JSON-olion {"p_low_barg":..,...} out-puskuriin. Palauttaa pituuden, tai -1 jos ei mahdu.
// Palauttaa myos sahkotehon (W) *power_w (NAN jos ei ole) UI:n offline-nayttoa varten.
int payload_build(const heltec_t *h, const payload_cfg_t *c, char *out, size_t n, float *power_w);
// Sahkoteho (offline-nayttoon): kaikkien virrallisten vaiheiden summa (1, 2 tai 3 vaihetta), tai NAN jos mittari ei lue
float payload_electrical_w(const heltec_t *h);
// Sahkoteho COP:lle ja electrical_power_w-kenttaan: yksi kuluttaja = payload_electrical_w; erilliset kanavat = COP:iin valittujen
// virrallisten kanavien summa (0 jos yksikaan valittu ei ole virrallinen). Mittari ei lue -> NAN.
float payload_electrical_cop_w(const heltec_t *h, const payload_cfg_t *c);
