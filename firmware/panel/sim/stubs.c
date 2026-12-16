// Simulaattorin taustaosat: kaikki laiterajapinnat tekaistuina (PC)
#include "ui_common.h"
#include "wifi_mgr.h"
#include "app_state.h"
#include "heltec.h"
#include "cloud.h"
#include "ota_panel.h"
#include "heltec_ota.h"
#include "sysinfo.h"
#include "supervisor.h"
#include "cfg.h"
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <time.h>

// ---- ohjattavat tilat (main.c asettaa) ----
heltec_t sim_h; link_state_t sim_link = LINK_OK; uint32_t sim_age = 400;
cl_status_t sim_cs; cl_assess_t sim_as; bool sim_have_as = true;
otap_status_t sim_os; hota_status_t sim_hs; app_state_t sim_st;
cl_project_t sim_projects[3] = {{"1", "Hämeentie 20 ILP", "Matti M.", "air_to_air_hp"}, {"2", "Kylmiö, Kuopio", "Kauppa Oy", "refrigeration"}, {"3", "Testi", "", "ground_source_hp"}};
int sim_nproj = 3; uint32_t sim_proj_seq = 1;

link_state_t heltec_snapshot(heltec_t *raw, heltec_t *shown, uint32_t *age)
{
    if (raw) *raw = sim_h;
    if (shown) link_mask_stale(&sim_h, sim_link, shown);
    if (age) *age = sim_age;
    return sim_link;
}
void heltec_stats(heltec_stats_t *s) { memset(s, 0, sizeof(*s)); s->lines = 8123; s->bad = 1; s->dropped = 0; }
void heltec_send_zero(void) {}
void app_state_get(app_state_t *o) { *o = sim_st; }
app_state_t *app_state_lock(void) { return &sim_st; }
void app_state_unlock(void) {}
void app_state_update(void (*fn)(app_state_t *, void *), void *a) { fn(&sim_st, a); }

void cloud_status(cl_status_t *s) { *s = sim_cs; }
#include <math.h>
bool assess_heating(const cl_assess_t *a, const char *equipment_type)
{
    if (a && a->mode >= 0) return a->mode == 1;
    if (a && isnan(a->heating_kw) && !isnan(a->cooling_kw)) return false;
    if (a && !isnan(a->heating_kw) && isnan(a->cooling_kw)) return true;
    if (equipment_type && (!strcmp(equipment_type, "chiller") || !strcmp(equipment_type, "air_conditioner")
                           || !strcmp(equipment_type, "cold_room") || !strcmp(equipment_type, "freezer"))) return false;
    return true;
}
bool cloud_assess(cl_assess_t *o) { if (!sim_have_as) return false; *o = sim_as; return true; }
void cloud_cmd_login(const char *e, const char *p) { printf("login %s\n", e); }
void cloud_cmd_logout(void) {}
void cloud_cmd_fetch_projects(void) { sim_proj_seq++; }
int cloud_projects(cl_project_t *out, int max, uint32_t *seq) { *seq = sim_proj_seq; if (max > 0) memcpy(out, sim_projects, sizeof(cl_project_t) * sim_nproj); return sim_nproj; }
void cloud_select_project(const cl_project_t *p) { printf("projekti %s\n", p->name); }
void cloud_settings_changed(void) {}
uint32_t cloud_beat(void) { return 0; }
bool cloud_recording_set(bool start) { (void)start; return true; }
void otap_status(otap_status_t *s) { *s = sim_os; }
void otap_check(void) {}
void otap_install(void) {}
void hota_status(hota_status_t *s) { *s = sim_hs; }
void hota_check(void) {}
void hota_install(void) {}
bool hota_busy(void) { return sim_hs.phase == HOTA_SENDING || sim_hs.phase == HOTA_DOWNLOADING; }
void sysinfo_get(sysinfo_t *s)
{
    memset(s, 0, sizeof(*s));
    strcpy(s->fw, "0.1.0"); strcpy(s->built, "Dec  2 2026 22:10:00"); strcpy(s->idf, "v5.5.6"); strcpy(s->chip, "ESP32-P4 rev v1.3"); strcpy(s->lcd, "V1");
    strcpy(s->hosted_host, "2.12.9"); strcpy(s->hosted_slave, "2.12.9"); strcpy(s->hw_id, "R1PANEL-30EDA0C1B2D4");
    s->uptime_s = 93784; s->heap_int = 312 * 1024; s->heap_psram = 27 * 1024 * 1024; s->rssi = -58;
}
void ui_be_click(void) {}
void ui_be_restart(void) { printf("restart\n"); }
rr_t sv_boot_reason(void) { return RR_POWERON; }
int sv_wdt_resets(void) { return 0; }
void sv_beat_ui(void) {}
uint32_t sv_uptime_s(void) { return 93784; }
static wifi_ap_t aps[] = {{"Koti-5G", -48, true}, {"Asiakas_guest", -61, false}, {"DNA-WIFI-1234", -72, true}, {"Telia-AB12", -80, true}};
esp_err_t wifi_mgr_scan_start(void) { return 0; }
bool wifi_mgr_scan_results(wifi_ap_t *o, int *n) { memcpy(o, aps, sizeof(aps)); *n = 4; return true; }
bool wifi_mgr_scanning(void) { return false; }
esp_err_t wifi_mgr_connect(const char *s, const char *p) { printf("connect %s\n", s); return 0; }
void wifi_mgr_forget(void) {}
