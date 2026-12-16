// PC-simulaattori: piirtaa R1-paneelin UI:n 1024x600 -puskuriin ja tallentaa kuvat ../shots/
#include "lvgl.h"
#include "ui.h"
#include "cfg.h"
#include "ui_common.h"
#include "touch_filter.h"
#include "heltec.h"
#include "cloud.h"
#include "ota_panel.h"
#include "heltec_ota.h"
#include "app_state.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

extern heltec_t sim_h; extern link_state_t sim_link; extern uint32_t sim_age; extern cl_status_t sim_cs; extern cl_assess_t sim_as; extern bool sim_have_as;
extern otap_status_t sim_os; extern hota_status_t sim_hs; extern app_state_t sim_st;
static uint16_t fb[1024 * 600];
static uint32_t s_ms = 100000;
uint32_t sim_ms_now(void) { return s_ms; }
static uint32_t tick_cb(void) { return s_ms; }
static void read_cb(lv_indev_t *i, lv_indev_data_t *d) { d->state = LV_INDEV_STATE_RELEASED; }
static void flush_cb(lv_display_t *d, const lv_area_t *a, uint8_t *px)
{
    int w = lv_area_get_width(a);
    for (int y = a->y1; y <= a->y2; y++) memcpy(&fb[y * 1024 + a->x1], px + (y - a->y1) * w * 2, w * 2);
    lv_display_flush_ready(d);
}
static void run(int ms) { for (int t = 0; t < ms; t += 5) { s_ms += 5; lv_timer_handler(); } }
static void shot(const char *name)
{
    run(700);
    lv_obj_invalidate(lv_screen_active()); lv_obj_invalidate(lv_layer_top()); lv_refr_now(NULL);
    char path[256]; snprintf(path, sizeof(path), "../shots/%s.ppm", name);
    FILE *f = fopen(path, "wb");
    fprintf(f, "P6\n1024 600\n255\n");
    for (int i = 0; i < 1024 * 600; i++) { uint16_t c = fb[i]; uint8_t rgb[3] = {(uint8_t)(((c >> 11) & 31) * 255 / 31), (uint8_t)(((c >> 5) & 63) * 255 / 63), (uint8_t)((c & 31) * 255 / 31)}; fwrite(rgb, 1, 3, f); }
    fclose(f); printf("kuva %s\n", name);
}
static lv_obj_t *find_scroller(lv_obj_t *r)
{
    uint32_t n = lv_obj_get_child_count(r);
    for (int i = (int)n - 1; i >= 0; i--) { lv_obj_t *c = lv_obj_get_child(r, i); if (lv_obj_get_scroll_dir(c) == LV_DIR_VER && lv_obj_has_flag(c, LV_OBJ_FLAG_SCROLLABLE)) return c; lv_obj_t *x = find_scroller(c); if (x) return x; }
    return NULL;
}
static lv_obj_t *find_btn_text(lv_obj_t *root, const char *txt)
{
    uint32_t n = lv_obj_get_child_count(root);
    for (uint32_t i = 0; i < n; i++) {
        lv_obj_t *c = lv_obj_get_child(root, i);
        if (lv_obj_check_type(c, &lv_label_class) && strstr(lv_label_get_text(c), txt)) return lv_obj_get_parent(c);
        lv_obj_t *r = find_btn_text(c, txt); if (r) return r;
    }
    return NULL;
}
static void click(const char *txt) { lv_obj_t *b = find_btn_text(lv_screen_active(), txt); if (!b) b = find_btn_text(lv_layer_top(), txt); if (!b) { printf("nappia '%s' ei loydy\n", txt); return; } lv_obj_send_event(b, LV_EVENT_CLICKED, NULL); run(100); }

static void data_ok(void)
{
    proto_init(&sim_h);
    sim_h.p_low = 4.52f; sim_h.p_high = 18.1f; sim_h.v_supply = 4.93f; sim_h.fault_low = sim_h.fault_high = sim_h.fault_supply = 0; sim_h.adc_ok = 1;
    sim_h.t_suction = 3.2f; sim_h.t_discharge = 78.5f; sim_h.t_expansion = -2.1f; sim_h.t_liquid = 33.3f;
    sim_h.t_cond_in = 28.4f; sim_h.t_cond_out = 40.5f; sim_h.t_evap_in = 2.0f; sim_h.t_evap_out = -1.5f;
    sim_h.has_pw = true; sim_h.pw.ok = true; sim_h.pw.age_ms = 420;
    sim_h.pw.l[0] = (pw_phase_t){NAN, NAN, NAN, NAN, false}; sim_h.pw.l[1] = (pw_phase_t){NAN, NAN, NAN, NAN, false}; sim_h.pw.l[2] = (pw_phase_t){231.4f, 2.113f, 468.2f, 0.94f, true}; sim_h.pw.n_on = 1; sim_h.pw.total_w = 468.2f; sim_h.pw.total_a = 2.113f;
    strcpy(sim_h.fw, "1.1.0-ap"); sim_h.uptime_s = 8123; sim_h.wdt_resets = 1; sim_h.brownouts = 0; strcpy(sim_h.reset_reason, "poweron"); sim_h.ap_clients = 1;
    sim_h.lora_cond_age_ms = 2400; sim_h.lora_evap_age_ms = 7800;
    sim_link = LINK_OK; sim_age = 420;
    memset(&sim_cs, 0, sizeof(sim_cs)); sim_cs.state = CL_OK; strcpy(sim_cs.msg, "Yhteys OK, tiedot lähtevät 5 s välein"); strcpy(sim_cs.email, "enn@example.com"); strcpy(sim_cs.project, "Hämeentie 20 ILP"); sim_cs.live_only = true;
    memset(&sim_as, 0, sizeof(sim_as)); sim_as.valid = true; sim_as.age_s = 6; sim_as.cop = 3.42f; sim_as.heating_kw = 1.6f; sim_as.cooling_kw = NAN; sim_as.power_w = 468; sim_as.superheat = 6.1f; sim_as.subcool = 4.3f; sim_as.evap_sat = -3.0f; sim_as.cond_sat = 38.5f;
    sim_as.estimated = true; strcpy(sim_as.flow_src, "estimated"); sim_as.n = 3;
    strcpy(sim_as.it[0].level, "ok"); strcpy(sim_as.it[0].title, "Tulistus ja alijäähdytys normaalit"); strcpy(sim_as.it[0].text, "Tulistus 6,1 K ja alijäähdytys 4,3 K ovat tavoitealueella.");
    strcpy(sim_as.it[1].level, "limitation"); strcpy(sim_as.it[1].title, "Ilmavirtaa ei ole mitattu"); strcpy(sim_as.it[1].text, "Lämmitysteho on arvio kompressorin ja ilmavirta-arvion perusteella; tarkenna mittaamalla ilmavirta."); strcpy(sim_as.it[1].action, "Syötä ilmavirta Android-sovelluksessa tai mittaa lauhtuma.");
    strcpy(sim_as.it[2].level, "warning"); strcpy(sim_as.it[2].title, "Kuumakaasu korkea"); strcpy(sim_as.it[2].text, "Kuumakaasun lämpötila 78,5 °C on korkea tälle painesuhteelle."); strcpy(sim_as.it[2].action, "Tarkista kylmäainemäärä ja höyrystimen puhtaus.");
    memset(&sim_st, 0, sizeof(sim_st)); sim_st.wifi = WIFI_ST_CONNECTED; strcpy(sim_st.ssid, "Koti-5G"); strcpy(sim_st.ip, "192.168.1.42"); sim_st.rssi = -52; strcpy(sim_st.host_ver, "2.12.9"); strcpy(sim_st.slave_ver, "2.12.9");
    memset(&sim_os, 0, sizeof(sim_os)); strcpy(sim_os.current, "0.1.0"); strcpy(sim_os.variant, "LCDv1-P4rev1"); strcpy(sim_os.slot, "ota_0"); sim_os.phase = OTAP_UPTODATE; strcpy(sim_os.msg, "Ajan tasalla (versio 0.1.0)");
    memset(&sim_hs, 0, sizeof(sim_hs)); sim_hs.phase = HOTA_AVAILABLE; strcpy(sim_hs.available, "1.2.0-ap"); strcpy(sim_hs.msg, "Uusi Heltec-versio 1.2.0-ap saatavilla (nyt 1.1.0-ap)");
}
int main(void)
{
    setenv("TZ", "EET-2EEST", 1); tzset();
    lv_init(); lv_tick_set_cb(tick_cb);
    lv_display_t *d = lv_display_create(1024, 600);
    static uint8_t buf[1024 * 600 * 2];
    lv_display_set_buffers(d, buf, NULL, sizeof(buf), LV_DISPLAY_RENDER_MODE_PARTIAL);
    lv_display_set_flush_cb(d, flush_cb); lv_display_set_color_format(d, LV_COLOR_FORMAT_RGB565);
    lv_indev_t *in = lv_indev_create(); lv_indev_set_type(in, LV_INDEV_TYPE_POINTER); lv_indev_set_read_cb(in, read_cb);
    data_ok();
    ui_init(d); run(500);
    shot("00_kaavio");
    ui_goto_page(1); run(400);
    shot("01_mittaus");
    sim_cs.live_only = false;
    run(800);
    shot("01b_mittaus_tallennetaan");
    sim_cs.live_only = true;
    sim_link = LINK_LOST; sim_age = 14000; sim_have_as = false; sim_cs.state = CL_NEED_LOGIN; strcpy(sim_cs.msg, "Ei kirjautunut pilveen"); sim_cs.email[0] = 0; sim_h.pw.ok = false;
    run(600); shot("02_mittaus_ei_dataa");
    data_ok(); sim_have_as = true; sim_h.t_cond_in = NAN; sim_h.t_evap_in = NAN; sim_h.pw.ok = false; sim_h.pw.total_w = NAN; for (int i = 0; i < 3; i++) sim_h.pw.l[i] = (pw_phase_t){NAN, NAN, NAN, NAN, false}; sim_h.pw.n_on = 0; sim_h.pw.total_a = NAN; sim_h.p_high = NAN; sim_h.fault_high = 1;
    run(600); shot("03_mittaus_viat");
    data_ok(); run(300);
    ui_goto_page(2); run(400); shot("04_analyytikko");
    sim_have_as = false; sim_cs.state = CL_NO_WIFI; strcpy(sim_cs.msg, "Ei Wi-Fi-yhteyttä"); run(500); shot("05_analyytikko_ei_pilvea");
    data_ok(); ui_goto_page(3); run(400); shot("06_anturit");
    sim_link = LINK_LOST; sim_age = 20000; run(400); shot("07_anturit_ei_dataa"); sim_link = LINK_OK; sim_age = 300;
    ui_goto_page(4); run(400); shot("08_asetukset");
    lv_obj_t *sc = find_scroller(lv_screen_active());
    if (sc) { lv_obj_scroll_to_y(sc, 520, LV_ANIM_OFF); run(100); shot("09_asetukset_pilvi"); lv_obj_scroll_to_y(sc, 1000, LV_ANIM_OFF); run(100);
        sim_hs.phase = HOTA_SENDING; sim_hs.pct = 42; strcpy(sim_hs.msg, "Siirretään Heltecille… 42 %"); sim_os.phase = OTAP_AVAILABLE; strcpy(sim_os.new_version, "0.1.1"); strcpy(sim_os.msg, "Uusi versio 0.1.1 saatavilla (nyt 0.1.0)"); run(400); shot("10_asetukset_paivitys");
        lv_obj_scroll_to_y(sc, 3000, LV_ANIM_OFF); run(100); shot("11_asetukset_tiedot"); lv_obj_scroll_to_y(sc, 0, LV_ANIM_OFF); }
    click("Valitse projekti"); run(300); shot("12_projektilista"); click("Sulje");
    click("Wi-Fi-haku"); run(500); shot("13_wifi");
    // kaavio muissa tiloissa
    click("Takaisin"); run(300);
    data_ok(); sim_have_as = true; ui_goto_page(0); run(500); shot("00_kaavio");
    sim_link = LINK_LOST; sim_age = 14000; sim_have_as = false; run(600); shot("00b_kaavio_ei_dataa");
    data_ok(); sim_have_as = true; sim_h.t_cond_in = NAN; sim_h.t_evap_in = NAN; sim_h.p_high = NAN; sim_h.fault_high = 1;
    run(600); shot("00c_kaavio_viat");
    // ILP-projekti: lammitys ja jaahdytys, tallennus kaynnissa
    cfg_set_str(CFG_PROJ_EQ, "air_to_air_hp");
    data_ok(); sim_have_as = true; sim_as.mode = 1; sim_cs.live_only = false; run(600); shot("00d_kaavio_ilp_lammitys");
    sim_as.mode = 0; sim_cs.live_only = true; run(600); shot("00e_kaavio_ilp_jaahdytys");
    cfg_set_str(CFG_PROJ_EQ, "");
    printf("valmis\n");
    return 0;
}
