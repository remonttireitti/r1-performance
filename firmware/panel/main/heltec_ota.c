// Heltecin firmware-paivitys paneelilta UART:n yli. Protokolla: ../../PROTOCOL.md (OTA-osio) / heltec/src/ota_logic.h.
//  manifest.heltec = {"version","binUrl","sizeBytes","sha256","sig"}; sig = ECDSA P-256 viestista "r1hlt1|<versio>|<koko>|<sha256hex>"
//  Kulku: haku -> (kayttajan vahvistus) -> lataus PSRAMiin -> SHA-256 + allekirjoitus -> ota_begin -> ota_data (pysayta-ja-odota, CRC32+base64) -> ota_end
// Ei blokkaavia kutsuja UI:sta: kaikki taustatehtavassa; valvoja (sv_beat_ota) ja task-WDT huomioitu.
#include "heltec_ota.h"
#include "ota_common.h"
#include "ota_frame.h"
#include "ota_panel.h"
#include "heltec.h"
#include "supervisor.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdarg.h>
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_heap_caps.h"
#include "mbedtls/sha256.h"
#include "cJSON.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
#include "freertos/queue.h"

static const char *TAG = "hota";
#define MAX_FW (4u * 1024 * 1024)
#define MIN_FW 4096u
#define CHUNK_REQ 256
#define ACK_TIMEOUT_MS 2500
#define MAX_RETRY 6
#define DL_CHUNK 4096

static SemaphoreHandle_t s_mux;
static bool ho_take(void) { if (!s_mux) return false; xSemaphoreTake(s_mux, portMAX_DELAY); return true; }
static void ho_give(void) { if (s_mux) xSemaphoreGive(s_mux); }
static hota_status_t s_s;
static volatile uint32_t s_beat;
static volatile int s_job;      // 1 = haku, 2 = asennus
static volatile bool s_busy;
static struct { char url[300]; uint32_t size; uint8_t sha[32]; char sha_hex[65]; char version[24]; } s_m;

typedef enum { RE_BEGIN, RE_ACK, RE_NACK, RE_END, RE_ABORT, RE_PROGRESS, RE_STATUS } re_type_t;
typedef struct { re_type_t t; int ok; uint32_t next, chunk, size; char err[20]; bool fatal, dup; } reply_t;
static QueueHandle_t s_q;

uint32_t hota_beat(void) { return s_beat; }
bool hota_busy(void) { return s_busy; }
static void beat(void) { s_beat++; sv_beat_ota(); }

static void setp(hota_phase_t ph, int pct, const char *fmt, ...) __attribute__((format(printf, 3, 4)));
static void setp(hota_phase_t ph, int pct, const char *fmt, ...)
{
    if (!ho_take()) return;
    s_s.phase = ph; s_s.pct = pct;
    va_list a; va_start(a, fmt); vsnprintf(s_s.msg, sizeof(s_s.msg), fmt, a); va_end(a);
    ho_give();
}
void hota_status(hota_status_t *s) { if (!ho_take()) { memset(s, 0, sizeof(*s)); return; } *s = s_s; ho_give(); }

// ---- Heltecin vastausrivit (lukijatehtavasta: ei blokkaa) ----
static void on_reply(const char *line, size_t len)
{
    cJSON *j = cJSON_ParseWithLength(line, len);
    if (!j) return;
    reply_t r; memset(&r, 0, sizeof(r));
    const cJSON *c = cJSON_GetObjectItemCaseSensitive(j, "cmd");
    const char *cmd = cJSON_IsString(c) ? c->valuestring : "";
    #define NUM(k, d) ({ const cJSON *_x = cJSON_GetObjectItemCaseSensitive(j, k); cJSON_IsNumber(_x) ? (uint32_t)_x->valuedouble : (d); })
    r.ok = (int)NUM("ok", 0xFFFFFFFFu);
    r.next = NUM("next", 0); r.chunk = NUM("chunk", 0); r.size = NUM("size", 0);
    r.fatal = NUM("fatal", 0) != 0; r.dup = NUM("dup", 0) != 0;
    const cJSON *e = cJSON_GetObjectItemCaseSensitive(j, "err");
    if (cJSON_IsString(e)) strlcpy(r.err, e->valuestring, sizeof(r.err));
    bool push = true;
    if (!strcmp(cmd, "ota_begin")) r.t = RE_BEGIN;
    else if (!strcmp(cmd, "ota_ack")) r.t = RE_ACK;
    else if (!strcmp(cmd, "ota_nack")) r.t = RE_NACK;
    else if (!strcmp(cmd, "ota_end")) r.t = RE_END;
    else if (!strcmp(cmd, "ota_abort")) r.t = RE_ABORT;
    else if (!strcmp(cmd, "ota_status")) r.t = RE_STATUS;
    else push = false;                      // ota_progress: vain sydamenlyonti
    cJSON_Delete(j);
    if (push && s_q) xQueueSend(s_q, &r, 0);
}

static bool wait_reply(reply_t *r, re_type_t want, uint32_t ms)
{
    uint32_t t0 = (uint32_t)(esp_timer_get_time() / 1000);
    while (1) {
        uint32_t el = (uint32_t)(esp_timer_get_time() / 1000) - t0;
        if (el >= ms) return false;
        uint32_t slice = ms - el > 500 ? 500 : ms - el;
        beat();
        if (xQueueReceive(s_q, r, pdMS_TO_TICKS(slice)) == pdTRUE) {
            if (r->t == want || r->t == RE_ABORT) return true;     // abort (aikakatkaisu) on aina mielenkiintoinen
            if (r->t == RE_NACK && want == RE_ACK) return true;
        }
    }
}

static const char *err_fi(const char *e)
{
    if (!strcmp(e, "size")) return "kuva ei mahdu Heltecin osioon";
    if (!strcmp(e, "flash_begin")) return "Heltecin flash ei avautunut";
    if (!strcmp(e, "header")) return "kuva ei ole Heltecin (ESP32-S3) kuva";
    if (!strcmp(e, "flash")) return "Heltecin flash-kirjoitus epäonnistui";
    if (!strcmp(e, "sha256")) return "Heltecin laskema SHA-256 ei täsmää";
    if (!strcmp(e, "busy")) return "Heltec on käynnistymässä uudelleen";
    if (!strcmp(e, "finish_failed")) return "Heltecin asennuksen päättäminen epäonnistui";
    if (!strcmp(e, "timeout")) return "Heltec keskeytti (aikakatkaisu)";
    if (!strcmp(e, "inactive")) return "Heltec ei ole OTA-tilassa";
    return e;
}

// ---- manifestin heltec-kentta ----
static int read_heltec(char *err, size_t en, char *notes, size_t nn)
{
    char murl[160];
    cJSON *j = otap_fetch_manifest(murl, sizeof(murl), err, en);
    if (!j) return -1;
    int rc = -1;
    cJSON *h = cJSON_GetObjectItemCaseSensitive(j, "heltec");
    if (!cJSON_IsObject(h)) { snprintf(err, en, "manifestissa ei ole Heltec-kenttää (ei julkaistu)"); goto out; }
    cJSON *v = cJSON_GetObjectItemCaseSensitive(h, "version"), *bu = cJSON_GetObjectItemCaseSensitive(h, "binUrl");
    cJSON *sz = cJSON_GetObjectItemCaseSensitive(h, "sizeBytes"), *sh = cJSON_GetObjectItemCaseSensitive(h, "sha256"), *sg = cJSON_GetObjectItemCaseSensitive(h, "sig");
    if (!cJSON_IsString(v) || !cJSON_IsString(bu) || !cJSON_IsNumber(sz) || !cJSON_IsString(sh) || !cJSON_IsString(sg) || strlen(v->valuestring) >= sizeof(s_m.version) || strlen(sh->valuestring) != 64) {
        snprintf(err, en, "Heltec-kenttä puutteellinen"); goto out; }
    uint32_t size = (uint32_t)sz->valuedouble;
    if (size < MIN_FW || size > MAX_FW) { snprintf(err, en, "Heltec-kuvan koko virheellinen"); goto out; }
    uint8_t sha[32];
    if (otap_unhex(sh->valuestring, sha, 32) != 32) { snprintf(err, en, "Heltec SHA-256 virheellinen"); goto out; }
    char msg[200];
    snprintf(msg, sizeof(msg), "r1hlt1|%s|%lu|%s", v->valuestring, (unsigned long)size, sh->valuestring);
    if (otap_verify_sig(msg, sg->valuestring)) { snprintf(err, en, "Heltec-allekirjoitus EI kelpaa"); goto out; }
    if (otap_resolve_url(murl, bu->valuestring, s_m.url, sizeof(s_m.url))) { snprintf(err, en, "Heltec binUrl virheellinen"); goto out; }
    s_m.size = size; memcpy(s_m.sha, sha, 32); strlcpy(s_m.sha_hex, sh->valuestring, sizeof(s_m.sha_hex)); strlcpy(s_m.version, v->valuestring, sizeof(s_m.version));
    cJSON *nt = cJSON_GetObjectItemCaseSensitive(h, "notes");
    if (cJSON_IsString(nt)) strlcpy(notes, nt->valuestring, nn); else notes[0] = 0;
    rc = 0;
out:
    cJSON_Delete(j);
    return rc;
}

static void do_check(void)
{
    heltec_t raw; uint32_t age; link_state_t ls = heltec_snapshot(&raw, NULL, &age);
    if (ls != LINK_OK || !raw.fw[0]) { setp(HOTA_ERROR, 0, "Heltec ei ole yhteydessä – versiota ei tiedetä"); return; }
    char err[120] = "", notes[160] = "";
    setp(HOTA_CHECKING, 0, "Haetaan Heltec-päivitystä…");
    if (read_heltec(err, sizeof(err), notes, sizeof(notes))) { setp(HOTA_ERROR, 0, "Haku epäonnistui: %s", err); return; }
    if (!ho_take()) return;
    strlcpy(s_s.current, raw.fw, sizeof(s_s.current)); strlcpy(s_s.available, s_m.version, sizeof(s_s.available)); strlcpy(s_s.notes, notes, sizeof(s_s.notes));
    ho_give();
    if (otap_version_cmp(s_m.version, raw.fw) > 0) setp(HOTA_AVAILABLE, 0, "Uusi Heltec-versio %s saatavilla (nyt %s)", s_m.version, raw.fw);
    else setp(HOTA_UPTODATE, 0, "Heltec on ajan tasalla (%s)", raw.fw);
}

static int send_frame(const uint8_t *d, uint32_t n, uint32_t seq, char *line, size_t cap)
{
    size_t l = ota_frame_data(line, cap, seq, d, n);
    return l ? heltec_write_line(line, l) : -1;
}

static void do_install(void)
{
    char err[120] = "";
    uint8_t *img = NULL; esp_http_client_handle_t h = NULL;
    mbedtls_sha256_context sc; mbedtls_sha256_init(&sc);
    char *line = malloc(512);
    bool ota_started = false, hooked = false;
    reply_t r;
    char why[48];
    if (!line) { snprintf(err, sizeof(err), "muisti"); goto fail; }
    { heltec_t raw; uint32_t age; if (heltec_snapshot(&raw, NULL, &age) != LINK_OK) { snprintf(err, sizeof(err), "Heltec ei ole yhteydessä"); goto fail; } }
    sv_ota_active(true);
    setp(HOTA_DOWNLOADING, 0, "Ladataan Heltec %s…", s_m.version);
    int64_t len = 0;
    h = otap_open_url(s_m.url, &len, why, sizeof(why));
    beat();
    if (!h) { snprintf(err, sizeof(err), "lataus ei alkanut (%.40s)", why); goto fail; }
    if (len > 0 && len != (int64_t)s_m.size) { snprintf(err, sizeof(err), "koko ei täsmää (%lld / %lu)", (long long)len, (unsigned long)s_m.size); goto fail; }
    img = heap_caps_malloc(s_m.size, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!img) { snprintf(err, sizeof(err), "muisti (PSRAM %lu t)", (unsigned long)s_m.size); goto fail; }
    mbedtls_sha256_starts(&sc, 0);
    uint32_t got = 0; int last_pct = -1;
    while (got < s_m.size) {
        int rr = esp_http_client_read(h, (char *)img + got, (int)(s_m.size - got < DL_CHUNK ? s_m.size - got : DL_CHUNK));
        beat();
        if (rr <= 0) { snprintf(err, sizeof(err), "yhteys katkesi (%lu/%lu t)", (unsigned long)got, (unsigned long)s_m.size); goto fail; }
        mbedtls_sha256_update(&sc, img + got, rr);
        got += rr;
        int pct = (int)((uint64_t)got * 100 / s_m.size);
        if (pct != last_pct) { last_pct = pct; setp(HOTA_DOWNLOADING, pct, "Ladataan Heltec %s… %d %%", s_m.version, pct); }
    }
    esp_http_client_close(h); esp_http_client_cleanup(h); h = NULL;
    uint8_t sha[32]; mbedtls_sha256_finish(&sc, sha);
    if (memcmp(sha, s_m.sha, 32)) { snprintf(err, sizeof(err), "SHA-256 ei täsmää"); goto fail; }
    if (img[0] != 0xE9) { snprintf(err, sizeof(err), "kuva ei ole ESP-kuva"); goto fail; }

    // ---- siirto ----
    if (heltec_snapshot(NULL, NULL, NULL) != LINK_OK) { snprintf(err, sizeof(err), "Heltec ei ole yhteydessä"); goto fail; }
    setp(HOTA_SENDING, 0, "Käynnistetään siirto Heltecille…");
    xQueueReset(s_q);
    heltec_hold_ping(true);
    heltec_set_ota_hook(on_reply); hooked = true;
    uint32_t chunk = CHUNK_REQ, next = 0, total_frames;
    bool begun = false;
    for (int t = 0; t < 3 && !begun; t++) {
        int bl = (int)ota_frame_begin(line, 512, s_m.size, s_m.sha_hex, CHUNK_REQ);
        if (heltec_write_line(line, bl)) { snprintf(err, sizeof(err), "UART ei auki"); goto fail; }
        if (!wait_reply(&r, RE_BEGIN, 4000)) continue;
        if (r.t == RE_BEGIN && r.ok == 1) { begun = true; chunk = r.chunk ? r.chunk : CHUNK_REQ; next = r.next; ota_started = true; break; }
        if (r.t == RE_BEGIN) { snprintf(err, sizeof(err), "Heltec hylkäsi: %s", err_fi(r.err)); goto fail; }
    }
    if (!begun) { snprintf(err, sizeof(err), "Heltec ei vastaa OTA-komentoon (vanha firmware?)"); goto fail; }
    ota_started = true;
    if (chunk < 16 || chunk > 256) { snprintf(err, sizeof(err), "Heltecin lohkokoko %lu ei kelpaa", (unsigned long)chunk); goto fail; }
    total_frames = (s_m.size + chunk - 1) / chunk;
    int retries = 0; last_pct = -1;
    while (next < total_frames) {
        uint32_t off = next * chunk, n = s_m.size - off < chunk ? s_m.size - off : chunk;
        if (send_frame(img + off, n, next, line, 512)) { snprintf(err, sizeof(err), "UART-lähetys epäonnistui"); goto fail; }
        beat();
        bool got_ack = wait_reply(&r, RE_ACK, ACK_TIMEOUT_MS);
        if (got_ack && r.t == RE_ACK) {
            if (r.next > total_frames) { snprintf(err, sizeof(err), "Heltecin kuittaus virheellinen"); goto fail; }
            if (r.next <= next) { if (++retries > MAX_RETRY) { snprintf(err, sizeof(err), "Heltec ei etene (kehys %lu)", (unsigned long)next); goto fail; } continue; }
            next = r.next;       // normaali / dup (Heltec kertoo mista jatketaan)
            retries = 0;
            int pct = (int)((uint64_t)next * chunk * 100 / s_m.size); if (pct > 100) pct = 100;
            if (pct != last_pct) { last_pct = pct; setp(HOTA_SENDING, pct, "Siirretään Heltecille… %d %%", pct); }
            continue;
        }
        if (got_ack && r.t == RE_NACK) {
            if (r.fatal) { snprintf(err, sizeof(err), "Heltec: %s", err_fi(r.err)); ota_started = false; goto fail; }
            if (r.next < total_frames && r.next != next && !strcmp(r.err, "seq")) { next = r.next; continue; }   // uudelleensynkronointi
        } else if (got_ack && r.t == RE_ABORT) { snprintf(err, sizeof(err), "Heltec keskeytti: %s", err_fi(r.err)); ota_started = false; goto fail; }
        if (++retries > MAX_RETRY) { snprintf(err, sizeof(err), "siirto katkesi (kehys %lu/%lu, %s)", (unsigned long)next, (unsigned long)total_frames, got_ack ? r.err : "ei kuittausta"); goto fail; }
        vTaskDelay(pdMS_TO_TICKS(50 * retries));       // pieni tauko: anna rivikokoajan palautua kohinasta
        xQueueReset(s_q);
    }
    setp(HOTA_SENDING, 100, "Heltec tarkistaa ja asentaa…");
    bool ended = false;
    for (int t = 0; t < 3 && !ended; t++) {
        if (heltec_write_line("{\"cmd\":\"ota_end\"}", 17)) { snprintf(err, sizeof(err), "UART ei auki"); goto fail; }
        if (!wait_reply(&r, RE_END, 12000)) continue;
        if (r.t == RE_END && r.ok == 1) { ended = true; break; }
        if (r.t == RE_END) { snprintf(err, sizeof(err), "Heltec: %s", err_fi(r.err)); ota_started = strcmp(r.err, "incomplete") == 0; goto fail; }
        if (r.t == RE_ABORT) { snprintf(err, sizeof(err), "Heltec keskeytti: %s", err_fi(r.err)); ota_started = false; goto fail; }
    }
    if (!ended) { snprintf(err, sizeof(err), "Heltec ei vahvistanut asennusta"); goto fail; }
    ota_started = false;
    heltec_set_ota_hook(NULL); hooked = false;
    heap_caps_free(img); img = NULL; free(line); line = NULL; mbedtls_sha256_free(&sc);

    // ---- odota uusi versio (PROTOCOL.md: fw = uusi + ota_state "pending" -> 30 s -> "valid"; vanha fw + "valid" = rollback) ----
    setp(HOTA_SENDING, 100, "Heltec käynnistyy uudelleen uudella versiolla…");
    bool seen = false, valid = false, rolled_back = false; uint32_t t0 = (uint32_t)(esp_timer_get_time() / 1000), t_seen = 0;
    while ((uint32_t)(esp_timer_get_time() / 1000) - t0 < 150000) {
        beat();
        vTaskDelay(pdMS_TO_TICKS(500));
        uint32_t el = (uint32_t)(esp_timer_get_time() / 1000) - t0;
        heltec_t raw; uint32_t age;
        if (heltec_snapshot(&raw, NULL, &age) != LINK_OK || age > 3000 || !raw.fw[0]) continue;
        if (!strcmp(raw.fw, s_m.version)) {
            if (!seen) { seen = true; t_seen = el; setp(HOTA_SENDING, 100, "Heltec käynnistyi uudella versiolla, odotetaan vahvistusta…"); }
            if (!strcmp(raw.ota_state, "valid") || (!raw.ota_state[0] && el - t_seen > 5000)) { valid = true; break; }   // vanha proto ilman ota_state: tyydytaan fw-vastaavuuteen
            if (el - t_seen > 90000) break;
        } else if (raw.uptime_s >= 0 && (uint32_t)raw.uptime_s + 4 < el / 1000 && !strcmp(raw.ota_state, "valid")) { rolled_back = true; break; }   // kayntiin ehtinyt, mutta vanha versio
    }
    heltec_hold_ping(false);
    sv_ota_active(false);
    if (!ho_take()) return;
    if (seen) strlcpy(s_s.current, s_m.version, sizeof(s_s.current));
    ho_give();
    if (valid) setp(HOTA_DONE, 100, "Heltec päivitetty versioon %s ja vahvistettu", s_m.version);
    else if (seen) setp(HOTA_DONE, 100, "Heltec käynnistyi versiolla %s; vahvistus (30 s) on vielä kesken", s_m.version);
    else if (rolled_back) setp(HOTA_ERROR, 0, "Päivitys epäonnistui: Heltec palasi vanhaan versioon (rollback)");
    else setp(HOTA_ERROR, 0, "Kuva siirrettiin, mutta Heltec ei palannut uuteen versioon 2,5 min kuluessa");
    return;
fail:
    ESP_LOGE(TAG, "Heltec-paivitys epaonnistui: %s", err);
    if (h) { esp_http_client_close(h); esp_http_client_cleanup(h); }
    if (ota_started && hooked) heltec_write_line("{\"cmd\":\"ota_abort\"}", 18);
    if (hooked) heltec_set_ota_hook(NULL);
    heltec_hold_ping(false);
    heap_caps_free(img); free(line); mbedtls_sha256_free(&sc);
    sv_ota_active(false);
    setp(HOTA_ERROR, 0, "Päivitys epäonnistui: %s", err);
}

static void hota_task(void *arg)
{
    while (1) {
        beat();
        int j = s_job;
        if (j) {
            s_busy = true;
            if (j == 1) do_check(); else do_install();
            s_job = 0; s_busy = false;
        }
        vTaskDelay(pdMS_TO_TICKS(200));
    }
}

void hota_check(void) { if (!s_job && !s_busy) { setp(HOTA_CHECKING, 0, "Haetaan…"); s_job = 1; } }
void hota_install(void)
{
    hota_status_t st; hota_status(&st);
    if (!s_job && !s_busy && st.phase == HOTA_AVAILABLE) { setp(HOTA_DOWNLOADING, 0, "Aloitetaan…"); s_job = 2; }
}

void hota_init(void)
{
    s_mux = xSemaphoreCreateMutex();
    s_q = xQueueCreate(8, sizeof(reply_t));
    memset(&s_s, 0, sizeof(s_s));
    // pino sisaiseen RAMiin (kuten OTA-tehtava); base64/TLS tarvitsevat tilaa
    xTaskCreate(hota_task, "hota", 10 * 1024, NULL, 4, NULL);
}
