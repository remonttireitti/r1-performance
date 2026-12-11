#pragma once
#include <stdbool.h>
#include <stdint.h>
#include "esp_err.h"

#define WIFI_SCAN_MAX 20
typedef struct { char ssid[33]; int8_t rssi; bool secure; } wifi_ap_t;

esp_err_t wifi_mgr_tcpip_init(void);  // esp_netif/lwIP, ennen kameratehtäviä
bool wifi_mgr_tcpip_ready(void);
esp_err_t wifi_mgr_init(void);
esp_err_t wifi_mgr_scan_start(void);
// palauttaa true kun skannaus valmis; kopioi tulokset
bool wifi_mgr_scan_results(wifi_ap_t *out, int *count);
bool wifi_mgr_scanning(void);
esp_err_t wifi_mgr_connect(const char *ssid, const char *pass);
void wifi_mgr_forget(void);
void wifi_mgr_poll_rssi(void);
void net_start_sntp(void);
