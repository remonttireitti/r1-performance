#pragma once
#include <stdbool.h>
#include <stdint.h>

typedef enum { WIFI_ST_NOT_CONFIGURED = 0, WIFI_ST_CONNECTING, WIFI_ST_CONNECTED, WIFI_ST_FAILED } wifi_st_t;

typedef struct {
    wifi_st_t wifi;
    char ssid[33];
    char ip[16];
    int rssi;
    bool time_synced;
    // Ethernet
    bool eth_present;
    bool eth_link;
    char eth_ip[16];
    // ESP-Hosted
    char host_ver[24];
    char slave_ver[40];
    bool hosted_mismatch;
    bool hosted_slave_unknown;
} app_state_t;

void app_state_get(app_state_t *out);
void app_state_update(void (*fn)(app_state_t *s, void *arg), void *arg);
app_state_t *app_state_lock(void);
void app_state_unlock(void);
