#include "cfg.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#ifdef ESP_PLATFORM
#include "nvs.h"
#include "esp_log.h"
static const char *TAG = "cfg";
void cfg_init(void) {}
bool cfg_get_str(const char *key, char *out, size_t n)
{
    nvs_handle_t h; out[0] = 0;
    if (nvs_open("r1p", NVS_READONLY, &h) != ESP_OK) return false;
    size_t l = n;
    esp_err_t e = nvs_get_str(h, key, out, &l);
    nvs_close(h);
    if (e != ESP_OK) { out[0] = 0; return false; }
    return out[0] != 0;
}
int cfg_set_str(const char *key, const char *val)
{
    nvs_handle_t h;
    if (nvs_open("r1p", NVS_READWRITE, &h) != ESP_OK) return -1;
    esp_err_t e = val[0] ? nvs_set_str(h, key, val) : nvs_erase_key(h, key);
    if (e == ESP_ERR_NVS_NOT_FOUND) e = ESP_OK;
    if (e == ESP_OK) e = nvs_commit(h);
    nvs_close(h);
    if (e != ESP_OK) ESP_LOGW(TAG, "NVS-kirjoitus %s: %s", key, esp_err_to_name(e));
    return e == ESP_OK ? 0 : -1;
}
int cfg_get_int(const char *key, int def)
{
    nvs_handle_t h; int32_t v = def;
    if (nvs_open("r1p", NVS_READONLY, &h) != ESP_OK) return def;
    if (nvs_get_i32(h, key, &v) != ESP_OK) v = def;
    nvs_close(h);
    return v;
}
int cfg_set_int(const char *key, int v)
{
    nvs_handle_t h;
    if (nvs_open("r1p", NVS_READWRITE, &h) != ESP_OK) return -1;
    esp_err_t e = nvs_set_i32(h, key, v);
    if (e == ESP_OK) e = nvs_commit(h);
    nvs_close(h);
    return e == ESP_OK ? 0 : -1;
}
#else
// PC: RAM
#define MAXK 24
static struct { char k[20]; char v[256]; } s_kv[MAXK];
void cfg_init(void) { memset(s_kv, 0, sizeof(s_kv)); }
static int find(const char *k, int create)
{
    int free_i = -1;
    for (int i = 0; i < MAXK; i++) {
        if (!strcmp(s_kv[i].k, k)) return i;
        if (!s_kv[i].k[0] && free_i < 0) free_i = i;
    }
    if (create && free_i >= 0) { snprintf(s_kv[free_i].k, sizeof(s_kv[free_i].k), "%s", k); return free_i; }
    return -1;
}
bool cfg_get_str(const char *key, char *out, size_t n)
{
    int i = find(key, 0); out[0] = 0;
    if (i < 0 || !s_kv[i].v[0]) return false;
    snprintf(out, n, "%s", s_kv[i].v); return true;
}
int cfg_set_str(const char *key, const char *val)
{
    int i = find(key, 1); if (i < 0) return -1;
    snprintf(s_kv[i].v, sizeof(s_kv[i].v), "%s", val); return 0;
}
int cfg_get_int(const char *key, int def) { char b[24]; return cfg_get_str(key, b, sizeof(b)) ? atoi(b) : def; }
int cfg_set_int(const char *key, int v) { char b[24]; snprintf(b, sizeof(b), "%d", v); return cfg_set_str(key, b); }
#endif

bool cfg_el_separate(void) { return cfg_get_int(CFG_EL_MODE, 0) == 1; }
uint8_t cfg_el_cop_mask(void) { return (uint8_t)(cfg_get_int(CFG_EL_COP, 7) & 7); }
void cfg_el_name(int ch, char *out, size_t n)
{
    static const char *keys[3] = {CFG_EL_NAME1, CFG_EL_NAME2, CFG_EL_NAME3};
    if (ch < 0 || ch > 2) { out[0] = 0; return; }
    if (!cfg_get_str(keys[ch], out, n)) snprintf(out, n, "L%d", ch + 1);
}
