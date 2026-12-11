#pragma once
// Jarjestelman tiedot Asetuksiin (laite: ui_backend.c, simulaattori: sim/)
#include <stdint.h>
typedef struct {
    char fw[24], built[32], idf[24], chip[40], lcd[8], hosted_host[24], hosted_slave[40], hw_id[24];
    uint32_t uptime_s, heap_int, heap_psram;
    int rssi;
} sysinfo_t;
void sysinfo_get(sysinfo_t *s);
