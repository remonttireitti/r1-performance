// WiFi ESP32-C6:n kautta (esp_wifi_remote + ESP-Hosted). Tunnukset vain NVS:ssa.
#include "wifi_mgr.h"
#include "app_state.h"
#include "sdkconfig.h"
#include <string.h>
#include <time.h>
#include "esp_log.h"
#include "esp_timer.h"
#include <stdlib.h>
#include "esp_wifi.h"
#include "esp_netif.h"
#include "esp_netif_sntp.h"
#include "esp_event.h"
#include "nvs.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"

static const char *TAG = "wifi";
static esp_netif_t *s_netif;
static char s_pend_ssid[33], s_pend_pass[65];
static bool s_pending_save;
static bool s_have_creds;
static int s_retries;
static volatile bool s_scanning, s_scan_done;
static wifi_ap_t s_aps[WIFI_SCAN_MAX];
static int s_ap_count;
static SemaphoreHandle_t s_mux;
static bool w_take(void) { if (!s_mux) return false; xSemaphoreTake(s_mux, portMAX_DELAY); return true; }
static void w_give(void) { if (s_mux) xSemaphoreGive(s_mux); }
static bool s_sntp_started;
void net_start_sntp(void);
static esp_timer_handle_t s_retry_timer;

static void set_state(wifi_st_t st, const char *ssid, const char *ip)
{
    app_state_t *s = app_state_lock();
    s->wifi = st;
    if (ssid) strlcpy(s->ssid, ssid, sizeof(s->ssid));
    if (ip) strlcpy(s->ip, ip, sizeof(s->ip));
    if (st != WIFI_ST_CONNECTED) { s->ip[0] = 0; s->rssi = 0; }
    app_state_unlock();
}

static bool nvs_load(char *ssid, char *pass)
{
    nvs_handle_t h;
    if (nvs_open("wifi", NVS_READONLY, &h) != ESP_OK) return false;
    size_t l1 = 33, l2 = 65;
    bool ok = nvs_get_str(h, "ssid", ssid, &l1) == ESP_OK && ssid[0];
    if (ok && nvs_get_str(h, "pass", pass, &l2) != ESP_OK) pass[0] = 0;
    nvs_close(h);
    return ok;
}

// v0.2.6: WiFi-tunnukset tallennetaan / poistetaan yhteisessa flash-ikkunassa (ei kesken kayton).
// esp_wifi itse ei kirjoita flashiin (esp_wifi_set_storage(WIFI_STORAGE_RAM)).
static void nvs_save(const char *ssid, const char *pass)
{
    // Tallennus vasta onnistuneen yhteyden jalkeen; harvinainen kayttajan toiminto (DSI on cache-safe).
    nvs_handle_t h;
    if (nvs_open("wifi", NVS_READWRITE, &h) != ESP_OK) return;
    nvs_set_str(h, "ssid", ssid);
    nvs_set_str(h, "pass", pass);
    nvs_commit(h);
    nvs_close(h);
    ESP_LOGI(TAG, "Wi-Fi-tunnukset tallennettu NVS:aan (SSID '%s')", ssid);
}
static void nvs_erase(void)
{
    nvs_handle_t h;
    if (nvs_open("wifi", NVS_READWRITE, &h) != ESP_OK) return;
    nvs_erase_all(h); nvs_commit(h); nvs_close(h);
}

void net_start_sntp(void)
{
    if (s_sntp_started) return;
    s_sntp_started = true;
    esp_sntp_config_t c = ESP_NETIF_SNTP_DEFAULT_CONFIG(CONFIG_R1P_NTP_SERVER);
    c.sync_cb = NULL;
    esp_netif_sntp_init(&c);
    ESP_LOGI(TAG, "SNTP kaynnistetty (%s)", CONFIG_R1P_NTP_SERVER);
}

static void apply_and_connect(const char *ssid, const char *pass)
{
    wifi_config_t wc = {0};
    strlcpy((char *)wc.sta.ssid, ssid, sizeof(wc.sta.ssid));
    strlcpy((char *)wc.sta.password, pass, sizeof(wc.sta.password));
    wc.sta.threshold.authmode = pass[0] ? WIFI_AUTH_WEP : WIFI_AUTH_OPEN;
    wc.sta.pmf_cfg.capable = true;
    wc.sta.scan_method = WIFI_ALL_CHANNEL_SCAN;
    wc.sta.sort_method = WIFI_CONNECT_AP_BY_SIGNAL;
    esp_wifi_set_config(WIFI_IF_STA, &wc);
    s_retries = 0;
    set_state(WIFI_ST_CONNECTING, ssid, NULL);
    ESP_LOGI(TAG, "Yhdistetaan '%s'...", ssid);
    esp_wifi_connect();
}

static void retry_cb(void *arg) { if (s_have_creds || s_pending_save) esp_wifi_connect(); }

static void on_event(void *arg, esp_event_base_t base, int32_t id, void *data)
{
    if (base == WIFI_EVENT && id == WIFI_EVENT_STA_START) {
        char ssid[33] = {0}, pass[65] = {0};
        if (nvs_load(ssid, pass)) {
            s_have_creds = true;
            apply_and_connect(ssid, pass);
        } else {
            ESP_LOGI(TAG, "Ei tallennettuja WiFi-tunnuksia - aseta naytolla (WiFi-asetukset)");
            set_state(WIFI_ST_NOT_CONFIGURED, "", NULL);
        }
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_STA_DISCONNECTED) {
        wifi_event_sta_disconnected_t *d = data;
        s_retries++;
        ESP_LOGW(TAG, "Yhteys katkesi / epaonnistui (syy %d), yritys %d", d->reason, s_retries);
        if (s_pending_save && s_retries >= 3) {
            // uudet tunnukset eivat toimi -> ei tallenneta
            ESP_LOGW(TAG, "Uudet tunnukset eivat toimineet, niita ei tallennettu");
            s_pending_save = false;
            set_state(WIFI_ST_FAILED, NULL, NULL);
            char ssid[33] = {0}, pass[65] = {0};
            if (nvs_load(ssid, pass)) { apply_and_connect(ssid, pass); }
            return;
        }
        if (!s_have_creds && !s_pending_save) return;
        set_state(s_retries >= 3 ? WIFI_ST_FAILED : WIFI_ST_CONNECTING, NULL, NULL);
        esp_timer_stop(s_retry_timer);
        esp_timer_start_once(s_retry_timer, (s_retries < 3 ? 2 : 10) * 1000000ULL);
    } else if (base == WIFI_EVENT && id == WIFI_EVENT_SCAN_DONE) {
        uint16_t n = WIFI_SCAN_MAX;
        wifi_ap_record_t *rec = calloc(WIFI_SCAN_MAX, sizeof(wifi_ap_record_t));
        int cnt = 0;
        if (rec && esp_wifi_scan_get_ap_records(&n, rec) == ESP_OK) {
            for (int i = 0; i < n; i++) {
                if (!rec[i].ssid[0]) continue;
                bool dup = false;
                for (int j = 0; j < cnt; j++) dup |= !strcmp(s_aps[j].ssid, (char *)rec[i].ssid);
                if (dup) continue;
                if (!w_take()) { cnt = 0; break; }
                strlcpy(s_aps[cnt].ssid, (char *)rec[i].ssid, 33);
                s_aps[cnt].rssi = rec[i].rssi;
                s_aps[cnt].secure = rec[i].authmode != WIFI_AUTH_OPEN;
                w_give();
                cnt++;
            }
        }
        free(rec);
        s_ap_count = cnt;
        ESP_LOGI(TAG, "Skannaus valmis: %d verkkoa", cnt);
        s_scanning = false;
        s_scan_done = true;
    } else if (base == IP_EVENT && id == IP_EVENT_STA_GOT_IP) {
        ip_event_got_ip_t *e = data;
        char ip[16];
        snprintf(ip, sizeof(ip), IPSTR, IP2STR(&e->ip_info.ip));
        wifi_config_t wc;
        esp_wifi_get_config(WIFI_IF_STA, &wc);
        ESP_LOGI(TAG, "Yhdistetty '%s', IP %s", (char *)wc.sta.ssid, ip);
        if (s_pending_save) {
            nvs_save(s_pend_ssid, s_pend_pass);
            s_pending_save = false;
            s_have_creds = true;
        }
        s_retries = 0;
        set_state(WIFI_ST_CONNECTED, (char *)wc.sta.ssid, ip);
        net_start_sntp();
    }
}

static volatile bool s_tcpip_ready;

bool wifi_mgr_tcpip_ready(void) { return s_tcpip_ready; }

esp_err_t wifi_mgr_tcpip_init(void)
{
    if (!s_mux) s_mux = xSemaphoreCreateMutex();
    if (s_tcpip_ready) return ESP_OK;
    esp_err_t e = esp_netif_init();
    if (e != ESP_OK) {
        ESP_LOGE(TAG, "esp_netif_init: %s", esp_err_to_name(e));
        return e;
    }
    s_tcpip_ready = true;
    return ESP_OK;
}

esp_err_t wifi_mgr_init(void)
{
    if (!s_mux) s_mux = xSemaphoreCreateMutex();
    const esp_timer_create_args_t ta = {.callback = retry_cb, .name = "wifi_retry"};
    esp_timer_create(&ta, &s_retry_timer);
    ESP_LOGI(TAG, "Alustetaan verkko (esp_netif, tapahtumasilmukka)");
    esp_err_t e0 = wifi_mgr_tcpip_init();
    if (e0 != ESP_OK) return e0;
    e0 = esp_event_loop_create_default();
    if (e0 != ESP_OK && e0 != ESP_ERR_INVALID_STATE) { ESP_LOGE(TAG, "event loop: %s", esp_err_to_name(e0)); return e0; }
    s_netif = esp_netif_create_default_wifi_sta();
    ESP_LOGI(TAG, "esp_wifi_init (ESP-Hosted -> C6)...");
    esp_netif_set_hostname(s_netif, "r1-paneeli");
    wifi_init_config_t cfg = WIFI_INIT_CONFIG_DEFAULT();
    esp_err_t err = esp_wifi_init(&cfg);
    if (err != ESP_OK) {
        ESP_LOGE(TAG, "esp_wifi_init epaonnistui: %s (C6/ESP-Hosted-yhteys?)", esp_err_to_name(err));
        set_state(WIFI_ST_FAILED, "", NULL);
        return err;
    }
    esp_event_handler_register(WIFI_EVENT, ESP_EVENT_ANY_ID, on_event, NULL);
    esp_event_handler_register(IP_EVENT, IP_EVENT_STA_GOT_IP, on_event, NULL);
    esp_wifi_set_storage(WIFI_STORAGE_RAM);   // tunnukset vain omassa NVS-nimiavaruudessa
    esp_wifi_set_mode(WIFI_MODE_STA);
    return esp_wifi_start();
}

esp_err_t wifi_mgr_scan_start(void)
{
    if (s_scanning) return ESP_OK;
    s_scan_done = false;
    s_scanning = true;
    wifi_scan_config_t sc = {.show_hidden = false};
    esp_err_t err = esp_wifi_scan_start(&sc, false);
    if (err != ESP_OK) { s_scanning = false; ESP_LOGW(TAG, "Skannaus: %s", esp_err_to_name(err)); }
    return err;
}

bool wifi_mgr_scanning(void) { return s_scanning; }

bool wifi_mgr_scan_results(wifi_ap_t *out, int *count)
{
    if (!s_scan_done) return false;
    if (!w_take()) return false;
    memcpy(out, s_aps, sizeof(wifi_ap_t) * s_ap_count);
    *count = s_ap_count;
    w_give();
    s_scan_done = false;
    return true;
}

esp_err_t wifi_mgr_connect(const char *ssid, const char *pass)
{
    strlcpy(s_pend_ssid, ssid, sizeof(s_pend_ssid));
    strlcpy(s_pend_pass, pass, sizeof(s_pend_pass));
    s_pending_save = true;
    esp_timer_stop(s_retry_timer);
    esp_wifi_disconnect();
    apply_and_connect(ssid, pass);
    return ESP_OK;
}

void wifi_mgr_forget(void)
{
    nvs_erase();
    s_have_creds = false;
    s_pending_save = false;
    esp_timer_stop(s_retry_timer);
    esp_wifi_disconnect();
    set_state(WIFI_ST_NOT_CONFIGURED, "", NULL);
    ESP_LOGI(TAG, "WiFi-tunnukset poistettu");
}

void wifi_mgr_poll_rssi(void)
{
    app_state_t st; app_state_get(&st);
    if (st.wifi != WIFI_ST_CONNECTED) return;
    wifi_ap_record_t ap;
    if (esp_wifi_sta_get_ap_info(&ap) == ESP_OK) {
        app_state_t *s = app_state_lock(); s->rssi = ap.rssi; app_state_unlock();
    }
}
