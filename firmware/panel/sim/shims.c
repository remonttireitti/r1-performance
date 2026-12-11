// Host-toteutukset: muistin NVS, esp_timer simulaattorin kellosta
#include "nvs.h"
#include "esp_timer.h"
#include <string.h>
#include <stdlib.h>
#include <stdio.h>
extern uint32_t sim_ms_now(void);
int64_t esp_timer_get_time(void) { return (int64_t)sim_ms_now() * 1000; }
typedef struct { char ns[16], key[16]; void *v; size_t len; } ent_t;
static ent_t s_e[64]; static int s_n; static const char *s_ns[8]; static int s_nns;
esp_err_t nvs_open(const char *ns, nvs_open_mode_t m, nvs_handle_t *h)
{
    for (int i = 0; i < s_nns; i++) if (!strcmp(s_ns[i], ns)) { *h = i; return ESP_OK; }
    s_ns[s_nns] = strdup(ns); *h = s_nns++; return ESP_OK;
}
static ent_t *find(nvs_handle_t h, const char *k)
{
    for (int i = 0; i < s_n; i++) if (!strcmp(s_e[i].ns, s_ns[h]) && !strcmp(s_e[i].key, k)) return &s_e[i];
    return NULL;
}
esp_err_t nvs_get_blob(nvs_handle_t h, const char *k, void *v, size_t *len)
{
    ent_t *e = find(h, k); if (!e) return ESP_ERR_NVS_NOT_FOUND;
    if (*len < e->len) return ESP_FAIL; memcpy(v, e->v, e->len); *len = e->len; return ESP_OK;
}
esp_err_t nvs_set_blob(nvs_handle_t h, const char *k, const void *v, size_t len)
{
    ent_t *e = find(h, k);
    if (!e) { e = &s_e[s_n++]; strcpy(e->ns, s_ns[h]); strcpy(e->key, k); }
    free(e->v); e->v = malloc(len); memcpy(e->v, v, len); e->len = len; return ESP_OK;
}
esp_err_t nvs_commit(nvs_handle_t h) { return ESP_OK; }
void nvs_close(nvs_handle_t h) {}
const char *esp_err_to_name(esp_err_t e) { return e ? "VIRHE" : "ESP_OK"; }
