#include "cloud.h"
#include <string.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include "sdkconfig.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_mac.h"
#include "esp_app_desc.h"
#include "esp_http_client.h"
#include "esp_crt_bundle.h"
#include "esp_heap_caps.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
#include "cJSON.h"
#include "cfg.h"
#include "heltec.h"
#include "payload.h"
#include "wifi_mgr.h"
#include "app_state.h"
#include "supervisor.h"
#include "rec_logic.h"

static const char *TAG = "pilvi";
#define BASE CONFIG_R1P_SUPABASE_URL
#define ANON CONFIG_R1P_SUPABASE_ANON_KEY
#define HTTP_TIMEOUT_MS 10000
#define SAMPLE_MS 2000          // yksi nayte / 2 s
#define SEND_MS 6000            // lahetys 6 s valein (~3 naytetta)
#define ASSESS_MS 10000
#define Q_MAX 30                // jonossa enintaan 30 naytetta (~1 min offline), vanhin pois
#define RESP_MAX (64 * 1024)

typedef struct { char *json; } sample_t;

static SemaphoreHandle_t s_mux;
static bool c_take(void) { if (!s_mux) return false; xSemaphoreTake(s_mux, portMAX_DELAY); return true; }
static void c_give(void) { if (s_mux) xSemaphoreGive(s_mux); }
static cl_status_t s_st;
static cl_project_t s_projects[CL_MAX_PROJECTS];
static int s_nproj; static uint32_t s_proj_seq;
static cl_assess_t *s_as; static uint32_t s_as_ms; static bool s_as_have;
static volatile uint32_t s_beat;
static sample_t s_q[Q_MAX]; static int s_qn;
static uint32_t s_sample_seq, s_boot_unix;
static char s_hw[24];
static volatile int s_rec_req;            // rec_cmd_t, jonossa pilvitehtavalle (rec_busy pitaa UI:n lukossa)
static uint32_t s_rec_req_ms, s_rec_hold_ms;   // pyynnon aika; virheilmoituksen pito (ms)
static volatile bool s_poll_now;         // hae tallennustila heti (projektin vaihto)
static char s_pass[72]; static volatile int s_cmd;   // 1 login, 2 logout, 3 fetch projects
static char s_login_email[64];
static char s_access[1400]; static uint32_t s_access_exp_ms;    // access token vain RAM:ssa
static uint32_t s_last_ingest_ok_ms; static bool s_have_ingest;
static char s_devkey[70], s_devid[40];
static volatile bool s_cfg_dirty;

static uint32_t now_ms(void) { return (uint32_t)(esp_timer_get_time() / 1000); }
uint32_t cloud_beat(void) { return s_beat; }
static void beat(void) { s_beat++; sv_beat_net(); }

static void set_state(cl_state_t st, const char *fmt, ...) __attribute__((format(printf, 2, 3)));
static void set_state(cl_state_t st, const char *fmt, ...)
{
    va_list a; va_start(a, fmt);
    if (!c_take()) { va_end(a); return; }
    cl_state_t prev_st = s_st.state;
    char prev[sizeof(s_st.msg)];
    strlcpy(prev, s_st.msg, sizeof(prev));
    s_st.state = st;
    vsnprintf(s_st.msg, sizeof(s_st.msg), fmt, a);
    bool changed = prev_st != st || strcmp(prev, s_st.msg) != 0;
    c_give();
    va_end(a);
    if (changed) ESP_LOGI(TAG, "%s", s_st.msg);
}

void cloud_status(cl_status_t *s)
{
    if (!s_mux) {
        memset(s, 0, sizeof(*s));
        s->state = CL_NO_WIFI;
        strlcpy(s->msg, "Käynnistyy…", sizeof(s->msg));
        s->ingest_age_s = UINT32_MAX;
        return;
    }
    if (!c_take()) return;
    *s = s_st;
    s->queued = s_qn;
    s->ingest_age_s = s_have_ingest ? (now_ms() - s_last_ingest_ok_ms) / 1000 : UINT32_MAX;
    c_give();
    s->live_only = cfg_get_int(CFG_LIVE_ONLY, 1) != 0;
    cfg_get_str(CFG_EMAIL, s->email, sizeof(s->email));
    cfg_get_str(CFG_PROJ_NAME, s->project, sizeof(s->project));
    strlcpy(s->hw_id, s_hw, sizeof(s->hw_id));
}

int cloud_projects(cl_project_t *out, int max, uint32_t *seq)
{
    if (!c_take()) { if (seq) *seq = 0; return 0; }
    int n = s_nproj < max ? s_nproj : max;
    memcpy(out, s_projects, n * sizeof(cl_project_t));
    if (seq) *seq = s_proj_seq;
    c_give();
    return n;
}

void cloud_select_project(const cl_project_t *p)
{
    if (!p || !p->id[0]) return;
    char old[40] = {0}; cfg_get_str(CFG_PROJ_ID, old, sizeof(old));
    if (strcmp(old, p->id) != 0) { cfg_set_int(CFG_LIVE_ONLY, 1); s_poll_now = true; }   // uuden projektin tila tulee palvelimelta
    cfg_set_str(CFG_PROJ_ID, p->id); cfg_set_str(CFG_PROJ_NAME, p->name); cfg_set_str(CFG_PROJ_EQ, p->eq);
    s_cfg_dirty = true;
    ESP_LOGI(TAG, "Projekti valittu ja tallennettu: id=%s nimi=%s", p->id, p->name[0] ? p->name : "(nimetön)");
    set_state(CL_BUSY, "Projekti: %s", p->name[0] ? p->name : p->id);
}
void cloud_settings_changed(void) { s_cfg_dirty = true; }
// Tallennuksen aloitus/lopetus palvelimen jaksolle. false = edellinen komento kesken (ohita napautus).
bool cloud_recording_set(bool start)
{
    if (!c_take()) return false;
    bool ok = !s_st.rec_busy;
    if (ok) { s_st.rec_busy = true; s_rec_req_ms = now_ms(); s_rec_req = start ? REC_CMD_START : REC_CMD_STOP; }
    c_give();
    return ok;
}
void cloud_cmd_login(const char *email, const char *password)
{
    strlcpy(s_login_email, email, sizeof(s_login_email));
    strlcpy(s_pass, password, sizeof(s_pass));
    s_cmd = 1;
}
void cloud_cmd_logout(void) { s_cmd = 2; }
void cloud_cmd_fetch_projects(void) { s_cmd = 3; }

bool cloud_assess(cl_assess_t *out)
{
    if (!c_take()) return false;
    bool ok = s_as_have;
    if (ok) { *out = *s_as; out->age_s = (now_ms() - s_as_ms) / 1000; }
    c_give();
    return ok;
}

// ---------- HTTP ----------
typedef struct { char *buf; size_t n, cap; } rbuf_t;
static esp_err_t http_ev(esp_http_client_event_t *e)
{
    rbuf_t *r = e->user_data;
    if (e->event_id == HTTP_EVENT_ON_DATA && r && r->buf) {
        size_t room = r->cap - 1 - r->n;
        size_t c = (size_t)e->data_len < room ? (size_t)e->data_len : room;
        memcpy(r->buf + r->n, e->data, c); r->n += c; r->buf[r->n] = 0;
    }
    return ESP_OK;
}

// Palauttaa HTTP-koodin, tai -1 verkkovirhe. resp saa JSON-rungon (NUL-paatteinen).
static int http_do(esp_http_client_method_t m, const char *path, const char *token, const char *devkey, const char *body, rbuf_t *resp)
{
    char url[200]; snprintf(url, sizeof(url), "%s%s", BASE, path);
    esp_http_client_config_t c = {.url = url, .method = m, .timeout_ms = HTTP_TIMEOUT_MS, .crt_bundle_attach = esp_crt_bundle_attach,
                                  .event_handler = http_ev, .user_data = resp, .buffer_size = 2048, .buffer_size_tx = 4096, .keep_alive_enable = false};
    esp_http_client_handle_t h = esp_http_client_init(&c);
    if (!h) return -1;
    esp_http_client_set_header(h, "apikey", ANON);
    if (token && token[0]) { static char bh[1500]; snprintf(bh, sizeof(bh), "Bearer %s", token); esp_http_client_set_header(h, "Authorization", bh); }
    if (devkey && devkey[0]) esp_http_client_set_header(h, "x-device-key", devkey);
    if (body) { esp_http_client_set_header(h, "Content-Type", "application/json"); esp_http_client_set_post_field(h, body, strlen(body)); }
    if (resp) { resp->n = 0; if (resp->buf) resp->buf[0] = 0; }
    esp_err_t e = esp_http_client_perform(h);
    int code = e == ESP_OK ? esp_http_client_get_status_code(h) : -1;
    if (e != ESP_OK) ESP_LOGW(TAG, "HTTP %s: %s", path, esp_err_to_name(e));
    esp_http_client_cleanup(h);
    beat();
    return code;
}

static const char *json_str(cJSON *o, const char *k) { cJSON *v = cJSON_GetObjectItemCaseSensitive(o, k); return cJSON_IsString(v) ? v->valuestring : NULL; }

// Virheviesti suomeksi palvelimen vastauksesta
static void err_text(int code, const char *body, char *out, size_t n)
{
    if (code < 0) { snprintf(out, n, "Ei yhteyttä palvelimeen"); return; }
    cJSON *j = body && body[0] ? cJSON_Parse(body) : NULL;
    const char *m = j ? (json_str(j, "error") ? json_str(j, "error") : json_str(j, "error_description") ? json_str(j, "error_description") : json_str(j, "msg") ? json_str(j, "msg") : json_str(j, "message")) : NULL;
    if (m && strstr(m, "Invalid login")) snprintf(out, n, "Väärä sähköposti tai salasana");
    else if (m) snprintf(out, n, "Palvelin (%d): %.60s", code, m);
    else snprintf(out, n, "Palvelinvirhe %d", code);
    cJSON_Delete(j);
}

// ---------- auth ----------
static bool tokens_from_json(const char *body, bool store_refresh)
{
    cJSON *j = cJSON_Parse(body);
    if (!j) return false;
    const char *at = json_str(j, "access_token"), *rt = json_str(j, "refresh_token");
    cJSON *ex = cJSON_GetObjectItemCaseSensitive(j, "expires_in");
    bool ok = at && rt && strlen(at) < sizeof(s_access);
    if (ok) {
        strlcpy(s_access, at, sizeof(s_access));
        int sec = cJSON_IsNumber(ex) ? (int)ex->valuedouble : 3600;
        s_access_exp_ms = now_ms() + (uint32_t)(sec > 120 ? sec - 90 : sec / 2) * 1000u;
        if (store_refresh) cfg_set_str(CFG_REFRESH, rt);
    }
    cJSON_Delete(j);
    return ok;
}

static bool do_login(rbuf_t *rb)
{
    char body[240];
    cJSON *o = cJSON_CreateObject();
    cJSON_AddStringToObject(o, "email", s_login_email); cJSON_AddStringToObject(o, "password", s_pass);
    char *js = cJSON_PrintUnformatted(o); cJSON_Delete(o);
    snprintf(body, sizeof(body), "%s", js ? js : "{}"); if (js) { memset(js, 0, strlen(js)); cJSON_free(js); }
    int c = http_do(HTTP_METHOD_POST, "/auth/v1/token?grant_type=password", NULL, NULL, body, rb);
    memset(body, 0, sizeof(body)); memset(s_pass, 0, sizeof(s_pass));
    if (c == 200 && tokens_from_json(rb->buf, true)) {
        cfg_set_str(CFG_EMAIL, s_login_email);
        cfg_set_str(CFG_DEV_KEY, ""); cfg_set_str(CFG_DEV_ID, "");   // uusi kayttaja -> rekisteroi laite uudelleen
        ESP_LOGI(TAG, "Kirjautuminen onnistui");
        return true;
    }
    char m[100]; err_text(c, rb->buf, m, sizeof(m));
    set_state(CL_NEED_LOGIN, "Kirjautuminen epäonnistui: %s", m);
    return false;
}

// 1 = ok, 0 = hylatty (kirjaudu uudelleen), -1 = verkkovirhe (yrita myohemmin)
static int do_refresh(rbuf_t *rb)
{
    char rt[160]; if (!cfg_get_str(CFG_REFRESH, rt, sizeof(rt))) return 0;
    char body[220]; snprintf(body, sizeof(body), "{\"refresh_token\":\"%s\"}", rt);
    int c = http_do(HTTP_METHOD_POST, "/auth/v1/token?grant_type=refresh_token", NULL, NULL, body, rb);
    memset(body, 0, sizeof(body)); memset(rt, 0, sizeof(rt));
    if (c == 200 && tokens_from_json(rb->buf, true)) return 1;
    if (c == 400 || c == 401 || c == 403) { ESP_LOGW(TAG, "Refresh hylatty (%d)", c); return 0; }
    return -1;
}

static bool do_register(rbuf_t *rb)
{
    char body[200]; const esp_app_desc_t *ad = esp_app_get_description();
    snprintf(body, sizeof(body), "{\"p_hardware_id\":\"%s\",\"p_name\":\"R1-paneeli\",\"p_firmware_version\":\"%s\"}", s_hw, ad->version);
    int c = http_do(HTTP_METHOD_POST, "/rest/v1/rpc/r1_register_device", s_access, NULL, body, rb);
    if (c < 200 || c > 299) { char m[100]; err_text(c, rb->buf, m, sizeof(m)); set_state(CL_ERROR, "Laiterekisteröinti: %s", m); return false; }
    cJSON *j = cJSON_Parse(rb->buf);
    cJSON *k = j ? cJSON_GetObjectItemCaseSensitive(j, "device_key") : NULL, *id = j ? cJSON_GetObjectItemCaseSensitive(j, "device_id") : NULL;
    bool ok = cJSON_IsString(k) && strlen(k->valuestring) == 64;
    if (ok) { cfg_set_str(CFG_DEV_KEY, k->valuestring); if (cJSON_IsString(id)) cfg_set_str(CFG_DEV_ID, id->valuestring); ESP_LOGI(TAG, "Laite rekisteröity: %s HTTP %d", s_hw, c); }
    else set_state(CL_ERROR, "Laiterekisteröinti: avain puuttuu vastauksesta");
    cJSON_Delete(j);
    return ok;
}

// ---------- tallennuksen synkronointi ----------
static void rec_done(void) { if (c_take()) { s_st.rec_busy = false; c_give(); } }
static void rec_fail(const char *msg)
{
    s_rec_req = 0; s_rec_hold_ms = now_ms() + 8000;
    set_state(CL_ERROR, "%s", msg);
    rec_done();
}
// Palvelimen tila -> paikallinen NVS (live_only 0 = tallentaa). UNKNOWN ei muuta mitaan. Vain jos projekti ei vaihtunut.
static void rec_apply(rec_obs_t o, const char *pid_used)
{
    if (o == REC_UNKNOWN) return;
    char cur[40] = {0}; cfg_get_str(CFG_PROJ_ID, cur, sizeof(cur));
    if (!pid_used || strcmp(cur, pid_used) != 0) return;
    int want = o == REC_ON ? 0 : 1;
    if (cfg_get_int(CFG_LIVE_ONLY, 1) != want) { cfg_set_int(CFG_LIVE_ONLY, want); ESP_LOGI(TAG, "Tallennus palvelimen mukaan: %s", o == REC_ON ? "PÄÄLLÄ" : "POIS"); }
}

static void do_rec_cmd(rbuf_t *rb, rec_cmd_t c)
{
    char pid[40];
    if (!cfg_get_str(CFG_PROJ_ID, pid, sizeof(pid))) { rec_fail("Tallennus: valitse projekti"); return; }
    if (c == REC_CMD_START) {
        // Vain yksi tallennus kerrallaan: jos toisessa projektissa on avoin jakso, ei aloiteta.
        // (Palvelin tarkistaa vain saman projektin; lopullinen esto vaatii palvelinmuutoksen.)
        int g = http_do(HTTP_METHOD_GET, "/functions/v1/r1-monitor-ingest", s_access, s_devkey, NULL, rb);
        if (g != 200) {
            if (g == 401) s_access_exp_ms = 0;
            rec_fail("Tallennus: muiden projektien tilaa ei voitu tarkistaa");
            return;
        }
        cJSON *lj = cJSON_Parse(rb->buf);
        char other[48] = {0};
        bool busy = rec_other_open(lj, pid, other, sizeof(other));
        cJSON_Delete(lj);
        if (busy) {
            char m[112];
            snprintf(m, sizeof(m), "Toinen tallennus käynnissä: %.40s", other[0] ? other : "toinen projekti");
            ESP_LOGW(TAG, "Tallennus start estetty: %s", m);
            rec_fail(m);
            return;
        }
    }
    char body[160];
    snprintf(body, sizeof(body), "{\"hardware_id\":\"%s\",\"project_id\":\"%s\",\"recording\":\"%s\"}", s_hw, pid, rec_cmd_text(c));
    int code = http_do(HTTP_METHOD_POST, "/functions/v1/r1-monitor-ingest", s_access, s_devkey, body, rb);
    cJSON *j = code == 200 ? cJSON_Parse(rb->buf) : NULL;
    rec_obs_t o = rec_parse_cmd_reply(code, j, c);
    cJSON_Delete(j);
    if (o != REC_UNKNOWN) {
        rec_apply(o, pid);
        ESP_LOGI(TAG, "Tallennus %s: HTTP %d, nyt %s, projekti id=%s", rec_cmd_text(c), code, o == REC_ON ? "PÄÄLLÄ" : "POIS", pid);
        rec_done();
        return;
    }
    char m[100];
    if (code == 200) snprintf(m, sizeof(m), "vastauksessa ei tallennustilaa");
    else err_text(code, rb->buf, m, sizeof(m));
    ESP_LOGW(TAG, "Tallennus %s epäonnistui: HTTP %d %s", rec_cmd_text(c), code, m);
    if (code == 401) s_access_exp_ms = 0;
    char msg[112]; snprintf(msg, sizeof(msg), "Tallennus: %s", m);
    rec_fail(msg);
}

// Ilman naytteita (esim. Heltec poissa) opitaan webista aloitettu/lopetettu tallennus GET:lla (ei sydamentykytta). Virheet hiljaa.
static void do_rec_poll(rbuf_t *rb, const char *pid)
{
    int c = http_do(HTTP_METHOD_GET, "/functions/v1/r1-monitor-ingest", s_access, s_devkey, NULL, rb);
    if (c == 401) s_access_exp_ms = 0;
    if (c != 200) return;
    cJSON *j = cJSON_Parse(rb->buf);
    rec_apply(rec_parse_projects(j, pid), pid);
    cJSON_Delete(j);
}

static void do_projects(rbuf_t *rb)
{
    int c = http_do(HTTP_METHOD_GET, "/functions/v1/r1-monitor-ingest", s_access, s_devkey, NULL, rb);
    if (c != 200) { char m[100]; err_text(c, rb->buf, m, sizeof(m)); set_state(CL_ERROR, "Projektilista: %s", m); return; }
    cJSON *j = cJSON_Parse(rb->buf);
    cJSON *arr = j ? cJSON_GetObjectItemCaseSensitive(j, "projects") : NULL;
    int n = 0;
    if (!c_take()) return;
    memset(s_projects, 0, sizeof(s_projects));
    cJSON *p;
    cJSON_ArrayForEach(p, arr) {
        if (n >= CL_MAX_PROJECTS) break;
        const char *id = json_str(p, "id"), *name = json_str(p, "name");
        if (!id || strlen(id) >= sizeof(s_projects[0].id)) continue;
        strlcpy(s_projects[n].id, id, sizeof(s_projects[n].id));
        strlcpy(s_projects[n].name, name ? name : "(nimetön)", sizeof(s_projects[n].name));
        const char *cu = json_str(p, "customer"); if (cu) strlcpy(s_projects[n].customer, cu, sizeof(s_projects[n].customer));
        const char *eq = json_str(p, "equipment_type"); if (eq) strlcpy(s_projects[n].eq, eq, sizeof(s_projects[n].eq));
        n++;
    }
    s_nproj = n; s_proj_seq++;
    c_give();
    { char sel[40]; if (cfg_get_str(CFG_PROJ_ID, sel, sizeof(sel))) rec_apply(rec_parse_projects(j, sel), sel); }
    cJSON_Delete(j);
    ESP_LOGI(TAG, "Projektilista HTTP 200, %d projektia, laite=%s", n, s_hw);
}

// ---------- naytteet ----------
static void iso_time(time_t t, char *out, size_t n)
{
    struct tm tm; gmtime_r(&t, &tm);
    strftime(out, n, "%Y-%m-%dT%H:%M:%SZ", &tm);
}

static void q_push(char *json)
{
    if (!c_take()) return;
    if (s_qn >= Q_MAX) { free(s_q[0].json); memmove(&s_q[0], &s_q[1], sizeof(sample_t) * (Q_MAX - 1)); s_qn--; }
    s_q[s_qn++].json = json;
    c_give();
}

static void take_sample(void)
{
    heltec_t raw, shown; uint32_t age;
    link_state_t ls = heltec_snapshot(&raw, &shown, &age);
    if (ls != LINK_OK) return;     // vanhaa dataa ei lahteta tuoreena
    payload_cfg_t pc = {.heating = true, .ilp = false, .el_separate = cfg_el_separate(), .el_cop_mask = cfg_el_cop_mask(),
        .panel_info = true, .reset_reason = (int)sv_boot_reason(), .uptime_s = sv_uptime_s(),
        .boot_count = sv_boot_count(), .fault_resets = sv_wdt_resets()};
    char eq[24]; if (cfg_get_str(CFG_PROJ_EQ, eq, sizeof(eq))) pc.ilp = !strcmp(eq, "air_to_air_hp");
    size_t cap = 2600;
    char *buf = heap_caps_malloc(cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    char *pl = heap_caps_malloc(2000, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!buf || !pl) { free(buf); free(pl); return; }
    float pw;
    if (payload_build(&raw, &pc, pl, 2000, &pw) < 0) { free(buf); free(pl); return; }
    char ts[24]; iso_time(time(NULL), ts, sizeof(ts));
    snprintf(buf, cap, "{\"sample_id\":\"pnl-%lu-%lu\",\"recorded_at\":\"%s\",\"payload\":%s,\"calculated\":{}}", (unsigned long)s_boot_unix, (unsigned long)s_sample_seq++, ts, pl);
    free(pl);
    q_push(buf);
}

static bool do_ingest(rbuf_t *rb)
{
    if (!c_take()) return false;
    int n = s_qn;
    c_give();
    if (n > 20) n = 20;
    char pid[40]; cfg_get_str(CFG_PROJ_ID, pid, sizeof(pid));
    const esp_app_desc_t *ad = esp_app_get_description();
    size_t cap = 600 + (size_t)n * 2700;
    char *body = heap_caps_malloc(cap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!body) return false;
    size_t len = snprintf(body, cap, "{\"hardware_id\":\"%s\",\"firmware_version\":\"%s\",\"project_id\":\"%s\",\"live_only\":%s,\"readings\":[",
                          s_hw, ad->version, pid, cfg_get_int(CFG_LIVE_ONLY, 1) ? "true" : "false");
    if (!c_take()) return false;
    for (int i = 0; i < n; i++) {
        size_t l = strlen(s_q[i].json);
        if (len + l + 4 >= cap) { n = i; break; }
        if (i) body[len++] = ',';
        memcpy(body + len, s_q[i].json, l); len += l;
    }
    c_give();
    len += snprintf(body + len, cap - len, "]}");
    int c = http_do(HTTP_METHOD_POST, "/functions/v1/r1-monitor-ingest", s_access, s_devkey, body, rb);
    free(body);
    int live = cfg_get_int(CFG_LIVE_ONLY, 1);
    char pname[48] = {0}; cfg_get_str(CFG_PROJ_NAME, pname, sizeof(pname));
    if (c >= 200 && c < 300) {
        if (!c_take()) return false;
        for (int i = 0; i < n; i++) free(s_q[i].json);
        memmove(&s_q[0], &s_q[n], sizeof(sample_t) * (s_qn - n)); s_qn -= n;
        s_st.sent_total += n; s_st.fails = 0; s_st.last_http = c;
        c_give();
        s_last_ingest_ok_ms = now_ms(); s_have_ingest = true;
        if (pid[0]) { cJSON *rj = cJSON_Parse(rb->buf); rec_apply(rec_parse_field(rj, pid), pid); cJSON_Delete(rj); }
        ESP_LOGI(TAG, "Lähetys HTTP %d ok, %d näytettä, projekti id=%s nimi=%s live_only=%d laite=%s",
                 c, n, pid[0] ? pid : "–", pname[0] ? pname : "–", live, s_hw);
        return true;
    }
    char m[100]; err_text(c, rb->buf, m, sizeof(m));
    if (!c_take()) return false;
    s_st.fails++; s_st.last_http = c; c_give();
    ESP_LOGW(TAG, "Lähetys HTTP %d epäonnistui: %s (projekti id=%s nimi=%s live_only=%d laite=%s)",
             c, m, pid[0] ? pid : "–", pname[0] ? pname : "–", live, s_hw);
    if (c == 401) s_access_exp_ms = 0;     // pakota tunnuksen uusinta
    set_state(CL_ERROR, "Lähetys: %s", m);
    return false;
}

static float fnum(cJSON *o, const char *k)
{
    cJSON *v = o ? cJSON_GetObjectItemCaseSensitive(o, k) : NULL;
    return cJSON_IsNumber(v) ? (float)v->valuedouble : NAN;
}

static bool do_assess(rbuf_t *rb)
{
    char pid[40]; cfg_get_str(CFG_PROJ_ID, pid, sizeof(pid));
    char body[160]; snprintf(body, sizeof(body), "{\"project_id\":\"%s\",\"hardware_id\":\"%s\"}", pid, s_hw);
    int c = http_do(HTTP_METHOD_POST, "/functions/v1/r1-monitor-assess", s_access, s_devkey, body, rb);
    if (c != 200) { char m[100]; err_text(c, rb->buf, m, sizeof(m)); set_state(CL_ERROR, "Analyysi: %s", m); return false; }
    cJSON *j = cJSON_Parse(rb->buf);
    if (!j) { set_state(CL_ERROR, "Analyysi: virheellinen vastaus"); return false; }
    cl_assess_t *a = heap_caps_calloc(1, sizeof(*a), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (a) a->mode = -1;
    if (!a) { cJSON_Delete(j); return false; }
    cJSON *calc = cJSON_GetObjectItemCaseSensitive(j, "calculated");
    a->cop = fnum(calc, "cop"); a->heating_kw = fnum(calc, "heating_capacity_kw"); a->cooling_kw = fnum(calc, "cooling_capacity_kw");
    a->power_w = fnum(calc, "electrical_power_w"); a->superheat = fnum(calc, "superheat_c"); a->subcool = fnum(calc, "subcooling_c");
    a->evap_sat = fnum(calc, "evap_saturation_c"); a->cond_sat = fnum(calc, "cond_saturation_c");
    cJSON *basis = calc ? cJSON_GetObjectItemCaseSensitive(calc, "cop_basis") : NULL;
    if (basis) {
        cJSON *est = cJSON_GetObjectItemCaseSensitive(basis, "estimated"); a->estimated = cJSON_IsTrue(est);
        const char *fs = json_str(basis, "flowSource"); if (fs) strlcpy(a->flow_src, fs, sizeof(a->flow_src));
        const char *md = json_str(basis, "mode");
        a->mode = md ? (!strcmp(md, "heating") ? 1 : !strcmp(md, "cooling") ? 0 : -1) : -1;
    }
    const char *ra = json_str(j, "recorded_at"); if (ra) strlcpy(a->recorded_at, ra, sizeof(a->recorded_at));
    const char *src = json_str(j, "source"); if (src) strlcpy(a->source, src, sizeof(a->source));
    cJSON *arr = cJSON_GetObjectItemCaseSensitive(j, "assessment"), *it;
    cJSON_ArrayForEach(it, arr) {
        if (a->n >= CL_MAX_ITEMS) break;
        cl_item_t *d = &a->it[a->n++];
        const char *s;
        if ((s = json_str(it, "level"))) strlcpy(d->level, s, sizeof(d->level));
        if ((s = json_str(it, "title"))) strlcpy(d->title, s, sizeof(d->title));
        if ((s = json_str(it, "explanation"))) strlcpy(d->text, s, sizeof(d->text));
        else if ((s = json_str(it, "summary"))) strlcpy(d->text, s, sizeof(d->text));
        if ((s = json_str(it, "action"))) strlcpy(d->action, s, sizeof(d->action));
    }
    a->valid = true;
    cJSON_Delete(j);
    if (!c_take()) return false;
    *s_as = *a; s_as_ms = now_ms(); s_as_have = true;
    c_give();
    free(a);
    return true;
}

// ---------- tehtava ----------
static bool wifi_up(void) { app_state_t s; app_state_get(&s); return s.wifi == WIFI_ST_CONNECTED; }
static bool time_ok(void) { return time(NULL) > 1700000000; }
static void sleep_beat(int ms) { for (int t = 0; t < ms; t += 200) { vTaskDelay(pdMS_TO_TICKS(200)); beat(); } }

static void cloud_task(void *arg)
{
    rbuf_t rb = {.cap = RESP_MAX};
    rb.buf = heap_caps_malloc(RESP_MAX, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    if (!rb.buf) { ESP_LOGE(TAG, "Vastauspuskuri puuttuu"); vTaskDelete(NULL); }
    uint32_t t_sample = 0, t_send = 0, t_assess = 0, backoff_until = 0;
    bool got_boot_time = false;
    cfg_get_str(CFG_DEV_KEY, s_devkey, sizeof(s_devkey));
    cfg_get_str(CFG_DEV_ID, s_devid, sizeof(s_devid));
    while (1) {
        beat();
        uint32_t n = now_ms();
        s_st.registered = s_devkey[0] != 0;
        if (s_st.rec_busy) {
            if (!wifi_up() || !time_ok()) rec_fail("Tallennus: ei yhteyttä");
            else if (n - s_rec_req_ms > 20000) rec_fail("Tallennus: ei vastausta");
        }
        if (!wifi_up()) { set_state(CL_NO_WIFI, "Ei Wi-Fi-yhteyttä – näytetään vain Heltecin raakadata"); sleep_beat(1000); continue; }
        if (!time_ok()) { set_state(CL_NO_TIME, "Odotetaan kellonaikaa (NTP)…"); sleep_beat(1000); continue; }
        if (!got_boot_time) { s_boot_unix = (uint32_t)time(NULL) - (uint32_t)(esp_timer_get_time() / 1000000); got_boot_time = true; }

        // komennot
        int cmd = s_cmd; s_cmd = 0;
        if (cmd == 2) { cfg_set_str(CFG_REFRESH, ""); cfg_set_str(CFG_DEV_KEY, ""); cfg_set_str(CFG_DEV_ID, ""); s_devkey[0] = 0; s_access[0] = 0; s_access_exp_ms = 0; set_state(CL_NEED_LOGIN, "Kirjauduttu ulos"); }
        if (cmd == 1) { set_state(CL_BUSY, "Kirjaudutaan…"); if (do_login(&rb)) { s_devkey[0] = 0; } }

        char rt[160];
        bool have_refresh = cfg_get_str(CFG_REFRESH, rt, sizeof(rt));
        memset(rt, 0, sizeof(rt));
        if (!have_refresh && !s_access[0]) { if (cmd != 1) set_state(CL_NEED_LOGIN, "Kirjaudu pilveen (Asetukset → Pilvi)"); if (s_st.rec_busy) rec_fail("Tallennus: kirjaudu pilveen"); sleep_beat(500); continue; }
        if (n < backoff_until && !s_rec_req) { sleep_beat(500); continue; }

        // access token
        if (!s_access[0] || n > s_access_exp_ms) {
            int r = do_refresh(&rb);
            if (r == 0) { s_access[0] = 0; cfg_set_str(CFG_REFRESH, ""); set_state(CL_NEED_LOGIN, "Kirjautuminen vanhentui – kirjaudu uudelleen"); continue; }
            if (r < 0) { set_state(CL_ERROR, "Tunnuksen uusinta epäonnistui, yritetään uudelleen"); backoff_until = now_ms() + 15000; continue; }
        }
        // laite
        if (!s_devkey[0]) {
            set_state(CL_BUSY, "Rekisteröidään laitetta…");
            if (!do_register(&rb)) { backoff_until = now_ms() + 20000; continue; }
            cfg_get_str(CFG_DEV_KEY, s_devkey, sizeof(s_devkey));
        }
        if (cmd == 3) { set_state(CL_BUSY, "Haetaan projektit…"); do_projects(&rb); }
        { int rq = s_rec_req; if (rq) { s_rec_req = 0; do_rec_cmd(&rb, (rec_cmd_t)rq); } }
        char pid[40];
        if (!cfg_get_str(CFG_PROJ_ID, pid, sizeof(pid))) { set_state(CL_NEED_PROJECT, "Valitse projekti (Asetukset → Pilvi)"); sleep_beat(500); continue; }

        n = now_ms();
        if (n - t_sample >= SAMPLE_MS) { t_sample = n; take_sample(); }
        bool ok_state = true;
        if (n - t_send >= SEND_MS || s_poll_now) {
            t_send = n; s_poll_now = false;
            if (s_qn > 0) ok_state = do_ingest(&rb);
            else do_rec_poll(&rb, pid);
            if (!ok_state) backoff_until = now_ms() + 10000;
        }
        n = now_ms();
        if (ok_state && n - t_assess >= ASSESS_MS) {
            t_assess = n;
            if (s_have_ingest || s_qn == 0) { if (!do_assess(&rb)) { ok_state = false; backoff_until = now_ms() + 10000; } }
        }
        s_cfg_dirty = false;
        if (ok_state && s_st.state != CL_OK && (s_have_ingest) && now_ms() >= s_rec_hold_ms) set_state(CL_OK, "Yhteys OK – raakadata lähtee, analyysi palvelimelta");
        sleep_beat(200);
    }
}

void cloud_hardware_id(char *out, size_t n)
{
    uint8_t mac[6] = {0};
    if (esp_read_mac(mac, ESP_MAC_EFUSE_FACTORY) != ESP_OK)
        (void)esp_efuse_mac_get_default(mac);
    snprintf(out, n, "R1-%02X%02X%02X%02X%02X%02X", mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
}

void cloud_prepare(void)
{
    if (s_mux) return;
    s_mux = xSemaphoreCreateMutex();
    if (!s_as) s_as = heap_caps_calloc(1, sizeof(*s_as), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    s_st.state = CL_NO_WIFI; strlcpy(s_st.msg, "Käynnistyy…", sizeof(s_st.msg));
}

void cloud_init(void)
{
    cloud_prepare();
    cloud_hardware_id(s_hw, sizeof(s_hw));
    char prev[24] = {0};
    bool have_prev = cfg_get_str(CFG_HW_ID, prev, sizeof(prev));
    if (!have_prev || strcmp(prev, s_hw) != 0) {
        ESP_LOGW(TAG, "Laitetunnus %s (aiempi %s) – laiteavain uusitaan paritusta varten", s_hw, have_prev && prev[0] ? prev : "–");
        cfg_set_str(CFG_DEV_KEY, "");
        cfg_set_str(CFG_DEV_ID, "");
        cfg_set_str(CFG_HW_ID, s_hw);
    }
    ESP_LOGI(TAG, "Laitetunnus %s", s_hw);
    static bool started;
    if (started) return;
    started = true;
    xTaskCreatePinnedToCore(cloud_task, "pilvi", 12288, NULL, 4, NULL, 1);
}

bool assess_heating(const cl_assess_t *a, const char *equipment_type)
{
    if (a && a->mode >= 0) return a->mode == 1;
    if (a && isnan(a->heating_kw) && !isnan(a->cooling_kw)) return false;
    if (a && !isnan(a->heating_kw) && isnan(a->cooling_kw)) return true;
    if (equipment_type && (!strcmp(equipment_type, "chiller") || !strcmp(equipment_type, "air_conditioner")
                           || !strcmp(equipment_type, "cold_room") || !strcmp(equipment_type, "freezer"))) return false;
    return true;
}
