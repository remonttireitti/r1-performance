#pragma once
// Paneelin ja Heltecin OTA:n jaetut apurit (manifestin haku, allekirjoitus, https-avaus). Toteutus: ota_panel.c
#include <stddef.h>
#include <stdint.h>
#include "esp_http_client.h"
void *otap_fetch_manifest(char *murl, size_t mn, char *err, size_t en);     // cJSON* (vapauta cJSON_Delete) tai NULL
int otap_verify_sig(const char *msg, const char *sig_hex);                  // 0 = ok
int otap_unhex(const char *s, uint8_t *o, int max);
esp_http_client_handle_t otap_open_url(const char *url, int64_t *len, char *why, size_t wn);
