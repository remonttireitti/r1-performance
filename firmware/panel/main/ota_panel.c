#include "ota_panel.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdarg.h>
#include "sdkconfig.h"
#include "esp_log.h"
#include "esp_ota_ops.h"
#include "esp_app_desc.h"
#include "esp_app_format.h"
#include "esp_http_client.h"
#include "esp_crt_bundle.h"
#include "esp_heap_caps.h"
#include "esp_timer.h"
#include "mbedtls/sha256.h"
#include "mbedtls/pk.h"
#include "cJSON.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
#include "cfg.h"
#include "display.h"
#include "supervisor.h"
#include "wifi_mgr.h"
#include "app_state.h"
#include "heltec.h"

static const char *TAG = "ota";
extern const char ota_pub_pem_start[] asm("_binary_ota_pub_pem_start");
extern const char ota_pub_pem_end[] asm("_binary_ota_pub_pem_end");

#ifdef CONFIG_R1P_LCD_V1
#define V_LCD "LCDv1"
#else
#define V_LCD "LCDv2"
#endif
#ifdef CONFIG_ESP32P4_SELECTS_REV_LESS_V3
#define V_REV "P4rev1"
#else
#define V_REV "P4rev3"
#endif
#define VARIANT V_LCD "-" V_REV
#define URL_MAX 160
#define CHUNK 4096
#define MANIFEST_MAX 12288

static SemaphoreHandle_t s_mux;
static bool o_take(void) { if (!s_mux) return false; xSemaphoreTake(s_mux, portMAX_DELAY); return true; }
static void o_give(void) { if (s_mux) xSemaphoreGive(s_mux); }
static otap_status_t s_s;
static volatile uint32_t s_beat;
static volatile int s_job;          // 1 = check, 2 = install
static struct { char url[300]; uint32_t size; uint8_t sha[32]; char version[24]; } s_m;

uint32_t otap_beat(void) { return s_beat; }
static void beat(void) { s_beat++; sv_beat_ota(); }

static void setp(otap_phase_t ph, int pct, const char *fmt, ...) __attribute__((format(printf, 3, 4)));
static void setp(otap_phase_t ph, int pct, const char *fmt, ...)
{
    va_list a; va_start(a, fmt);
    if (!o_take()) { va_end(a); return; }
    s_s.phase = ph; s_s.pct = pct; vsnprintf(s_s.msg, sizeof(s_s.msg), fmt, a);
    o_give();
    va_end(a);
}
void otap_status(otap_status_t *s) { if (!o_take()) { memset(s, 0, sizeof(*s)); return; } *s = s_s; o_give(); }

void otap_get_url(char *out, size_t n)
{
    if (!cfg_get_str(CFG_OTA_URL, out, n)) strlcpy(out, CONFIG_R1P_OTA_MANIFEST_URL, n);
}
int otap_set_url(const char *url)
{
    if (url[0] && strncmp(url, "https://", 8)) return -1;
    if (strlen(url) >= URL_MAX) return -2;
    return cfg_set_str(CFG_OTA_URL, url);
}

static int hexval(char c) { return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1; }
static int unhex(const char *s, uint8_t *o, int max)
{
    int n = 0;
    while (s[0] && s[1] && n < max) { int a = hexval(s[0]), b = hexval(s[1]); if (a < 0 || b < 0) return -1; o[n++] = (uint8_t)(a << 4 | b); s += 2; }
    return s[0] ? -1 : n;
}

typedef struct { char *buf; size_t n, cap; } mb_t;
static esp_err_t mb_ev(esp_http_client_event_t *e)
{
    mb_t *m = e->user_data;
    if (e->event_id == HTTP_EVENT_ON_DATA && m) {
        size_t room = m->cap - 1 - m->n, c = (size_t)e->data_len < room ? (size_t)e->data_len : room;
        memcpy(m->buf + m->n, e->data, c); m->n += c; m->buf[m->n] = 0;
    }
    return ESP_OK;
}

esp_http_client_handle_t otap_open_url(const char *url, int64_t *len, char *why, size_t wn)
{
    why[0] = 0;
    esp_http_client_config_t c = {.url = url, .timeout_ms = 10000, .crt_bundle_attach = esp_crt_bundle_attach, .buffer_size = 4096,
                                  .buffer_size_tx = 2048, .max_redirection_count = 5, .keep_alive_enable = false};
    esp_http_client_handle_t h = esp_http_client_init(&c);
    if (!h) { snprintf(why, wn, "init"); return NULL; }
    for (int i = 0; i < 6; i++) {
        esp_err_t oe = esp_http_client_open(h, 0);
        if (oe != ESP_OK) { snprintf(why, wn, "%s", esp_err_to_name(oe)); break; }
        int64_t l = esp_http_client_fetch_headers(h);
        int st = esp_http_client_get_status_code(h);
        if (st == 301 || st == 302 || st == 303 || st == 307 || st == 308) { esp_http_client_set_redirection(h); esp_http_client_close(h); continue; }
        if (st != 200) { snprintf(why, wn, "HTTP %d", st); break; }
        *len = l;
        return h;
    }
    esp_http_client_cleanup(h);
    return NULL;
}

// Hakee manifestin JSONin (jaettu: paneeli + Heltec). Palauttaa cJSON-olion (kutsuja vapauttaa) tai NULL + err.
void *otap_fetch_manifest(char *murl, size_t mn, char *err, size_t en)
{
    otap_get_url(murl, mn);
    char *buf = heap_caps_malloc(MANIFEST_MAX, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!buf) { snprintf(err, en, "muisti"); return NULL; }
    mb_t mb = {buf, 0, MANIFEST_MAX}; buf[0] = 0;
    esp_http_client_config_t c = {.url = murl, .timeout_ms = 10000, .crt_bundle_attach = esp_crt_bundle_attach, .event_handler = mb_ev, .user_data = &mb,
                                  .buffer_size = 2048, .max_redirection_count = 5};
    esp_http_client_handle_t h = esp_http_client_init(&c);
    esp_err_t e = h ? esp_http_client_perform(h) : ESP_FAIL;
    int st = h && e == ESP_OK ? esp_http_client_get_status_code(h) : -1;
    if (h) esp_http_client_cleanup(h);
    beat();
    if (st != 200) {
        if (st < 0) snprintf(err, en, "manifestia ei saatu (%s)", esp_err_to_name(e));
        else snprintf(err, en, "manifestia ei löydy (HTTP %d)", st);
        free(buf);
        return NULL;
    }
    cJSON *j = cJSON_Parse(buf);
    free(buf);
    if (!j) snprintf(err, en, "manifesti virheellinen");
    return j;
}

// ECDSA P-256 / SHA-256 -tarkistus upotetulla julkisella avaimella. msg = allekirjoitettu merkkijono, sig_hex = DER hex. 0 = ok
int otap_verify_sig(const char *msg, const char *sig_hex)
{
    uint8_t sig[80];
    int sl = unhex(sig_hex, sig, sizeof(sig));
    if (sl <= 0) return -1;
    uint8_t hash[32];
    mbedtls_sha256((const unsigned char *)msg, strlen(msg), hash, 0);
    mbedtls_pk_context pk; mbedtls_pk_init(&pk);
    int pe = mbedtls_pk_parse_public_key(&pk, (const unsigned char *)ota_pub_pem_start, ota_pub_pem_end - ota_pub_pem_start);
    if (!pe) pe = mbedtls_pk_verify(&pk, MBEDTLS_MD_SHA256, hash, 32, sig, sl);
    mbedtls_pk_free(&pk);
    return pe ? -1 : 0;
}

int otap_unhex(const char *s, uint8_t *o, int max) { return unhex(s, o, max); }

// Hakee manifestin, tarkistaa allekirjoituksen omalle variantille. 0 = ok (s_m taytetty)
static int read_manifest(char *err, size_t en, char *notes, size_t nn, char *ver, size_t vn)
{
    char murl[URL_MAX];
    cJSON *j = otap_fetch_manifest(murl, sizeof(murl), err, en);
    if (!j) return -1;
    int rc = -1;
    cJSON *vn_ = cJSON_GetObjectItemCaseSensitive(j, "versionName");
    cJSON *vars = cJSON_GetObjectItemCaseSensitive(j, "variants");
    cJSON *my = vars ? cJSON_GetObjectItemCaseSensitive(vars, VARIANT) : NULL;
    if (!cJSON_IsString(vn_) || strlen(vn_->valuestring) >= sizeof(s_m.version)) { snprintf(err, en, "manifestista puuttuu versio"); goto out; }
    if (!my) { snprintf(err, en, "manifestissa ei ole varianttia %s", VARIANT); goto out; }
    cJSON *bu = cJSON_GetObjectItemCaseSensitive(my, "binUrl"), *sz = cJSON_GetObjectItemCaseSensitive(my, "sizeBytes");
    cJSON *sh = cJSON_GetObjectItemCaseSensitive(my, "sha256"), *sg = cJSON_GetObjectItemCaseSensitive(my, "sig");
    if (!cJSON_IsString(bu) || !cJSON_IsNumber(sz) || !cJSON_IsString(sh) || !cJSON_IsString(sg)) { snprintf(err, en, "manifestin variantti puutteellinen"); goto out; }
    uint32_t size = (uint32_t)sz->valuedouble;
    uint8_t sha[32];
    if (unhex(sh->valuestring, sha, 32) != 32) { snprintf(err, en, "SHA-256/allekirjoitus virheellinen"); goto out; }
    char msg[200];
    snprintf(msg, sizeof(msg), "r1pnl1|%s|%s|%lu|%s", VARIANT, vn_->valuestring, (unsigned long)size, sh->valuestring);
    if (otap_verify_sig(msg, sg->valuestring)) { snprintf(err, en, "allekirjoitus EI kelpaa"); ESP_LOGE(TAG, "allekirjoitus ei kelpaa"); goto out; }
    if (otap_resolve_url(murl, bu->valuestring, s_m.url, sizeof(s_m.url))) { snprintf(err, en, "binUrl virheellinen"); goto out; }
    s_m.size = size; memcpy(s_m.sha, sha, 32); strlcpy(s_m.version, vn_->valuestring, sizeof(s_m.version));
    strlcpy(ver, vn_->valuestring, vn);
    cJSON *nt = cJSON_GetObjectItemCaseSensitive(j, "notes");
    if (cJSON_IsString(nt)) strlcpy(notes, nt->valuestring, nn); else notes[0] = 0;
    rc = 0;
out:
    cJSON_Delete(j);
    return rc;
}

static void do_check(void)
{
    char err[120] = "", notes[240] = "", ver[24] = "";
    setp(OTAP_CHECKING, 0, "Haetaan päivitystietoja…");
    if (read_manifest(err, sizeof(err), notes, sizeof(notes), ver, sizeof(ver))) { setp(OTAP_ERROR, 0, "Haku epäonnistui: %s", err); return; }
    const esp_app_desc_t *cur = esp_app_get_description();
    int c = otap_version_cmp(ver, cur->version);
    if (!o_take()) return;
    strlcpy(s_s.new_version, ver, sizeof(s_s.new_version)); strlcpy(s_s.notes, notes, sizeof(s_s.notes));
    o_give();
    if (c > 0) setp(OTAP_AVAILABLE, 0, "Uusi versio %s saatavilla (nyt %s)", ver, cur->version);
    else setp(OTAP_UPTODATE, 0, "Ajan tasalla (versio %s)", cur->version);
}

static void do_install(void)
{
    char err[120] = "";
    const esp_app_desc_t *cur = esp_app_get_description();
    uint8_t *img = NULL; esp_http_client_handle_t h = NULL; bool bl_off = false;
    mbedtls_sha256_context sc; mbedtls_sha256_init(&sc);
    esp_ota_handle_t oh = 0; bool began = false;
    uint8_t *buf = heap_caps_malloc(CHUNK, MALLOC_CAP_INTERNAL | MALLOC_CAP_8BIT);   // flash-kirjoitus sisaisesta RAMista
    const esp_partition_t *part = esp_ota_get_next_update_partition(NULL);
    char why[48];
    if (!buf || !part) { snprintf(err, sizeof(err), "muisti/osio puuttuu"); goto fail; }
    if (s_m.size < 200000 || s_m.size > part->size) { snprintf(err, sizeof(err), "virheellinen koko %lu", (unsigned long)s_m.size); goto fail; }
    sv_ota_active(true);
    setp(OTAP_DOWNLOADING, 0, "Ladataan %s…", s_m.version);
    int64_t len = 0;
    h = otap_open_url(s_m.url, &len, why, sizeof(why));
    beat();
    if (!h) { snprintf(err, sizeof(err), "lataus ei alkanut (%.40s)", why); goto fail; }
    if (len > 0 && len != (int64_t)s_m.size) { snprintf(err, sizeof(err), "koko ei täsmää (%lld / %lu)", (long long)len, (unsigned long)s_m.size); goto fail; }
    // Kuten kameravalvonnassa (v0.2.29): lataus ensin kokonaan PSRAMiin, flash-kirjoitus vasta tarkistuksen jalkeen, taustavalo pois.
    img = heap_caps_malloc(s_m.size, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!img) { snprintf(err, sizeof(err), "muisti (PSRAM %lu t)", (unsigned long)s_m.size); goto fail; }
    mbedtls_sha256_starts(&sc, 0);
    uint32_t got = 0; int64_t t0 = esp_timer_get_time(); int last_pct = -1;
    while (got < s_m.size) {
        int r = esp_http_client_read(h, (char *)img + got, (int)(s_m.size - got < CHUNK ? s_m.size - got : CHUNK));
        beat();
        if (r <= 0) { snprintf(err, sizeof(err), "yhteys katkesi (%lu/%lu t)", (unsigned long)got, (unsigned long)s_m.size); goto fail; }
        if (!got && r >= (int)(sizeof(esp_image_header_t) + sizeof(esp_image_segment_header_t) + sizeof(esp_app_desc_t))) {
            const esp_app_desc_t *d = (const esp_app_desc_t *)(img + sizeof(esp_image_header_t) + sizeof(esp_image_segment_header_t));
            if (d->magic_word != ESP_APP_DESC_MAGIC_WORD || strncmp(d->project_name, cur->project_name, sizeof(d->project_name)) ||
                strncmp(d->version, s_m.version, sizeof(d->version))) { snprintf(err, sizeof(err), "image ei ole r1panel %.20s", s_m.version); goto fail; }
        }
        mbedtls_sha256_update(&sc, img + got, r);
        got += r;
        int pct = (int)((uint64_t)got * 100 / s_m.size);
        if (pct != last_pct) { last_pct = pct; setp(OTAP_DOWNLOADING, pct, "Ladataan %s… %d %%", s_m.version, pct); }
    }
    esp_http_client_close(h); esp_http_client_cleanup(h); h = NULL;
    setp(OTAP_VERIFYING, 100, "Tarkistetaan…");
    uint8_t sha[32]; mbedtls_sha256_finish(&sc, sha);
    if (memcmp(sha, s_m.sha, 32)) { snprintf(err, sizeof(err), "SHA-256 ei täsmää"); goto fail; }
    setp(OTAP_WRITING, 100, "Asennetaan… näyttö sammuu hetkeksi");
    vTaskDelay(pdMS_TO_TICKS(1500));
    ESP_LOGI(TAG, "Ladattu ja tarkistettu (%lld s) -> kirjoitus flashiin, taustavalo pois", (long long)((esp_timer_get_time() - t0) / 1000000));
    display_backlight(0); bl_off = true;
    if (esp_ota_begin(part, s_m.size, &oh) != ESP_OK) { snprintf(err, sizeof(err), "esp_ota_begin"); goto fail; }
    began = true;
    for (uint32_t o = 0; o < s_m.size; o += CHUNK) {
        uint32_t n = s_m.size - o < CHUNK ? s_m.size - o : CHUNK;
        memcpy(buf, img + o, n);
        if (esp_ota_write(oh, buf, n) != ESP_OK) { snprintf(err, sizeof(err), "flash-kirjoitus epäonnistui"); goto fail; }
        beat();
    }
    heap_caps_free(img); img = NULL;
    esp_err_t e = esp_ota_end(oh); began = false;
    display_backlight(100); bl_off = false;
    if (e != ESP_OK) { snprintf(err, sizeof(err), "image ei kelpaa (%s)", esp_err_to_name(e)); goto fail; }
    { esp_app_desc_t d;
      if (esp_ota_get_partition_description(part, &d) != ESP_OK || strncmp(d.project_name, cur->project_name, sizeof(d.project_name)) ||
          strncmp(d.version, s_m.version, sizeof(d.version))) { snprintf(err, sizeof(err), "image ei ole r1panel %.20s", s_m.version); goto fail; } }
    if (esp_ota_set_boot_partition(part) != ESP_OK) { snprintf(err, sizeof(err), "käynnistysosion vaihto epäonnistui"); goto fail; }
    ESP_LOGW(TAG, "Paivitys %s asennettu osioon %s -> uudelleenkaynnistys", s_m.version, part->label);
    free(buf); mbedtls_sha256_free(&sc);
    setp(OTAP_REBOOT, 100, "Valmis – käynnistetään uudelleen…");
    sv_ota_active(false);
    vTaskDelay(pdMS_TO_TICKS(1500));
    sv_restart(RR_OTA_DONE);
    return;
fail:
    ESP_LOGE(TAG, "Paivitys epaonnistui: %s", err);
    if (h) { esp_http_client_close(h); esp_http_client_cleanup(h); }
    if (began) esp_ota_abort(oh);
    if (bl_off) display_backlight(100);
    heap_caps_free(img); free(buf); mbedtls_sha256_free(&sc);
    sv_ota_active(false);
    setp(OTAP_ERROR, 0, "Päivitys epäonnistui: %s", err);
}

static void ota_task(void *arg)
{
    while (1) {
        beat();
        int j = s_job; s_job = 0;
        if (j == 1) do_check();
        else if (j == 2) do_install();
        vTaskDelay(pdMS_TO_TICKS(200));
    }
}

void otap_check(void)
{
    otap_status_t s; otap_status(&s);
    if (s.phase == OTAP_CHECKING || s.phase == OTAP_DOWNLOADING || s.phase == OTAP_VERIFYING || s.phase == OTAP_WRITING || s.phase == OTAP_REBOOT) return;
    app_state_t a; app_state_get(&a);
    if (a.wifi != WIFI_ST_CONNECTED) { setp(OTAP_ERROR, 0, "Ei Wi-Fi-yhteyttä"); return; }
    setp(OTAP_CHECKING, 0, "Haetaan päivitystietoja…");
    s_job = 1;
}
void otap_install(void)
{
    otap_status_t s; otap_status(&s);
    if (s.phase != OTAP_AVAILABLE) return;
    setp(OTAP_DOWNLOADING, 0, "Aloitetaan…");
    s_job = 2;
}

// Merkitaan uusi versio toimivaksi vasta kun UI pyorii ja Heltec-lukija elaa (muuten bootloader palauttaa vanhan resetissa).
static void valid_task(void *arg)
{
    const esp_partition_t *run = esp_ota_get_running_partition();
    esp_ota_img_states_t st;
    bool pending = run && esp_ota_get_state_partition(run, &st) == ESP_OK && st == ESP_OTA_IMG_PENDING_VERIFY;
    if (!o_take()) return;
    s_s.pending_verify = pending; o_give();
    if (!pending) { vTaskDelete(NULL); }
    ESP_LOGW(TAG, "Uusi versio odottaa vahvistusta (pending verify)");
    uint32_t h0 = heltec_beat();
    for (int i = 0; i < 300; i++) {                // enintaan 5 min
        vTaskDelay(pdMS_TO_TICKS(1000));
        if (sv_ui_beats() >= 20 && sv_uptime_s() >= 10 && heltec_beat() > h0 + 50) {   // UI pyorinyt >= 5 s (kuten kameravalvonta) + UART-tehtava elossa
            esp_ota_mark_app_valid_cancel_rollback();
            ESP_LOGI(TAG, "Versio merkitty toimivaksi");
            if (!o_take()) return;
            s_s.pending_verify = false; o_give();
            vTaskDelete(NULL);
        }
    }
    ESP_LOGE(TAG, "Vahvistus jai tekematta 5 min -> seuraava reset palauttaa edellisen version");
    vTaskDelete(NULL);
}

void otap_init(void)
{
    s_mux = xSemaphoreCreateMutex();
    const esp_app_desc_t *cur = esp_app_get_description();
    strlcpy(s_s.current, cur->version, sizeof(s_s.current)); strlcpy(s_s.variant, VARIANT, sizeof(s_s.variant));
    const esp_partition_t *run = esp_ota_get_running_partition();
    strlcpy(s_s.slot, run ? run->label : "?", sizeof(s_s.slot));
    s_s.phase = OTAP_IDLE;
    ESP_LOGI(TAG, "Osio %s, variantti %s, versio %s", s_s.slot, VARIANT, cur->version);
    xTaskCreatePinnedToCore(ota_task, "ota", 8192, NULL, 3, NULL, 1);
    xTaskCreatePinnedToCore(valid_task, "otaok", 4096, NULL, 2, NULL, 1);
}
