#pragma once
// Heltecin raakadata -> bc-smartappin ingest-payload (avaimet kuten Android: R1PayloadMapper.kt). Puhdas C, host-testattu.
#include <stddef.h>
#include <stdbool.h>
#include "proto.h"

typedef struct {
    bool heating;          // kayttotila (Asetukset): lammitys
    int shelly_channel;    // 0 = summa (3-vaihe), 1..3 = yksi vaihe (oletus 3 = L3/C)
    bool ilp;              // projektin equipment_type == "air_to_air_hp" (ILP)
} payload_cfg_t;

// Kirjoittaa JSON-olion {"p_low_barg":..,...} out-puskuriin. Palauttaa pituuden, tai -1 jos ei mahdu.
// Palauttaa myos sahkotehon (W) *power_w (NAN jos ei ole) UI:n offline-nayttoa varten.
int payload_build(const heltec_t *h, const payload_cfg_t *c, char *out, size_t n, float *power_w);
// Sahkoteho / vaihe valinnan mukaan (offline-nayttoon): W tai NAN
float payload_electrical_w(const heltec_t *h, int shelly_channel);
