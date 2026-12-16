// Sivu 4: ASETUKSET - Wi-Fi-haku, pilvi (tili, projekti, kayttotila), paivitykset (paneeli + Heltec), tiedot, uudelleenkaynnistys
#include "ui_common.h"
#include "ui_fmt.h"
#include "app_state.h"
#include "wifi_mgr.h"
#include "cloud.h"
#include "cfg.h"
#include "ota_panel.h"
#include "heltec_ota.h"
#include "heltec.h"
#include "sysinfo.h"
#include "supervisor.h"
#include "rr_logic.h"
#include <stdio.h>
#include <string.h>
#include <stdlib.h>

static lv_obj_t *s_cont;
static lv_obj_t *s_wifi_st, *s_cl_st, *s_cl_acct, *s_cl_proj, *s_cl_hw, *s_cl_acct_btn, *s_cl_proj_btn;
static lv_obj_t *s_ota_ver, *s_ota_msg, *s_ota_bar, *s_ota_btn_check, *s_ota_btn_inst;
static lv_obj_t *s_hota_ver, *s_hota_msg, *s_hota_bar, *s_hota_btn_check, *s_hota_btn_inst;
static lv_obj_t *s_info[16];
static lv_obj_t *s_proj_modal, *s_proj_list, *s_proj_hint; static uint32_t s_proj_seq0; static uint32_t s_proj_t0;
static cl_project_t s_proj_cache[CL_MAX_PROJECTS];
// Sahkokanavat: yksi kuluttaja / erilliset kanavat
static lv_obj_t *s_el_box, *s_el_name_btn[3], *s_el_cop_cb[3];
static const char *EL_NAME_KEYS[3] = {CFG_EL_NAME1, CFG_EL_NAME2, CFG_EL_NAME3};

#define NINFO 14
static const char *INFO_NAMES[NINFO] = {"Versio", "Rakennettu", "Näyttö (LCD)", "Piiri", "ESP-Hosted P4 / C6", "Laite-ID", "Käynnissä", "Edellinen käynnistys", "Vikaresetit yhteensä", "Vapaa RAM (sis. / PSRAM)", "Wi-Fi-signaali", "Heltec firmware", "Heltec vahtikoira / brownout", "Heltec edellinen reset"};

static lv_obj_t *sec(const char *title)
{
    lv_obj_t *c = ui_card(s_cont);
    lv_obj_set_width(c, lv_pct(100)); lv_obj_set_height(c, LV_SIZE_CONTENT);
    lv_obj_set_style_pad_all(c, 16, 0);
    lv_obj_set_flex_flow(c, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_style_pad_row(c, 10, 0);
    ui_label(c, title, F24, C_TEXT);
    return c;
}
static lv_obj_t *row(lv_obj_t *card)
{
    lv_obj_t *r = ui_flex(card, LV_FLEX_FLOW_ROW, 14);
    lv_obj_set_width(r, lv_pct(100));
    lv_obj_set_flex_align(r, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    return r;
}
static lv_obj_t *wrap_lbl(lv_obj_t *p, const char *t, const lv_font_t *f, lv_color_t c)
{
    lv_obj_t *l = ui_label(p, t, f, c);
    lv_label_set_long_mode(l, LV_LABEL_LONG_WRAP); lv_obj_set_width(l, lv_pct(100));
    return l;
}
static lv_obj_t *btn(lv_obj_t *p, const char *t, lv_color_t col, lv_event_cb_t cb, int w)
{
    lv_obj_t *b = ui_btn(p, t, F20, col, cb, NULL);
    lv_obj_set_size(b, w, 56);
    return b;
}
static lv_obj_t *bar(lv_obj_t *p)
{
    lv_obj_t *b = lv_bar_create(p);
    lv_obj_set_size(b, lv_pct(100), 14);
    lv_obj_set_style_bg_color(b, C_CARD2, 0);
    lv_obj_set_style_bg_color(b, C_BLUE, LV_PART_INDICATOR);
    lv_bar_set_range(b, 0, 100);
    lv_obj_add_flag(b, LV_OBJ_FLAG_HIDDEN);
    return b;
}

// ---- Wi-Fi ----
static void wifi_open_cb(lv_event_t *e) { ui_wifi_open(); }

// ---- pilvi ----
static char s_email[80];
static void pass_cb(const char *pw, void *ctx) { if (pw[0]) { cloud_cmd_login(s_email, pw); ui_toast("Kirjaudutaan…", C_BLUE); } }
static void email_cb(const char *t, void *ctx) { if (!t[0]) return; strlcpy(s_email, t, sizeof(s_email)); ui_text_input_ex("Pilvitilin salasana (ei tallennu laitteelle)", "", 70, true, pass_cb, NULL); }
static void login_cb(lv_event_t *e)
{
    cl_status_t cs; cloud_status(&cs);
    if (cs.state == CL_NO_WIFI) { ui_toast("Yhdistä ensin Wi-Fiin", C_ORANGE); return; }
    ui_text_input("Pilvitilin sähköposti", cs.email, 70, email_cb, NULL);
}
static void logout_do(void *ctx) { cloud_cmd_logout(); }
static void logout_cb(lv_event_t *e) { ui_confirm(IC_USER, "Kirjaudu ulos?", "Laitteen tallennettu kirjautuminen poistetaan. Raakadatan lähetys pilveen loppuu.", "Kirjaudu ulos", C_RED, logout_do, NULL); }
static void acct_cb(lv_event_t *e)
{
    cl_status_t cs; cloud_status(&cs);
    if (cs.email[0] && cs.state != CL_NEED_LOGIN) logout_cb(e); else login_cb(e);
}
static void proj_pick_cb(lv_event_t *e)
{
    int i = (int)(intptr_t)lv_event_get_user_data(e);
    cloud_select_project(&s_proj_cache[i]);
    ui_modal_close(s_proj_modal); s_proj_modal = NULL; s_proj_list = NULL;
    ui_toast("Projekti valittu", C_GREEN);
}
static void proj_close_cb(lv_event_t *e) { ui_modal_close(s_proj_modal); s_proj_modal = NULL; s_proj_list = NULL; }
void ui_open_project_picker(void)
{
    cl_status_t cs; cloud_status(&cs);
    if (cs.state == CL_NO_WIFI || cs.state == CL_NEED_LOGIN || cs.state == CL_NO_TIME) { ui_toast("Kirjaudu pilveen ensin (Wi-Fi + tili)", C_ORANGE); return; }
    if (s_proj_modal) return;
    cl_project_t tmp[1]; (void)tmp; cloud_projects(s_proj_cache, 0, &s_proj_seq0);
    s_proj_modal = ui_modal(IC_PIN, "Valitse projekti", NULL, 640);
    s_proj_hint = ui_label(s_proj_modal, "Haetaan projekteja…", F20, C_DIM);
    s_proj_list = lv_obj_create(s_proj_modal);
    lv_obj_remove_style_all(s_proj_list);
    lv_obj_set_size(s_proj_list, lv_pct(100), 250);
    lv_obj_set_flex_flow(s_proj_list, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_style_pad_row(s_proj_list, 8, 0);
    lv_obj_add_flag(s_proj_list, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_scroll_dir(s_proj_list, LV_DIR_VER);
    lv_obj_t *r = ui_modal_btnrow(s_proj_modal);
    lv_obj_t *b = ui_btn(r, "Sulje", F24, C_CARD2, proj_close_cb, NULL); lv_obj_set_size(b, 220, 60);
    s_proj_t0 = lv_tick_get();
    cloud_cmd_fetch_projects();
}
static void proj_open_cb(lv_event_t *e) { (void)e; ui_open_project_picker(); }
static void proj_poll(void)
{
    if (!s_proj_modal) return;
    uint32_t seq; int n = cloud_projects(s_proj_cache, CL_MAX_PROJECTS, &seq);
    if (seq != s_proj_seq0) {
        s_proj_seq0 = seq;
        lv_obj_clean(s_proj_list);
        lv_label_set_text(s_proj_hint, n ? "Napauta projektia:" : "Ei avoimia projekteja tälle tilille.");
        for (int i = 0; i < n; i++) {
            char t[120]; snprintf(t, sizeof(t), "%s%s%s", s_proj_cache[i].name, s_proj_cache[i].customer[0] ? "  ·  " : "", s_proj_cache[i].customer);
            lv_obj_t *b = ui_btn(s_proj_list, t, F20, C_CARD2, proj_pick_cb, (void *)(intptr_t)i);
            lv_obj_set_size(b, lv_pct(100), 56);
        }
    } else if (lv_tick_elaps(s_proj_t0) > 20000 && !n) lv_label_set_text(s_proj_hint, "Haku ei onnistunut – katso pilven tila Asetuksista.");
}


// ---- sahkokanavat ----
static void el_refresh(void)
{
    if (!s_el_box) return;
    if (cfg_el_separate()) lv_obj_remove_flag(s_el_box, LV_OBJ_FLAG_HIDDEN); else lv_obj_add_flag(s_el_box, LV_OBJ_FLAG_HIDDEN);
    for (int i = 0; i < 3; i++) {
        char nm[32], t[48]; cfg_el_name(i, nm, sizeof(nm));
        snprintf(t, sizeof(t), "L%d: %s", i + 1, nm);
        ui_set_text(ui_btn_label(s_el_name_btn[i]), t);
    }
}
static void el_mode_cb(lv_event_t *e) { cfg_set_int(CFG_EL_MODE, (int)(intptr_t)lv_event_get_user_data(e) == 1 ? 1 : 0); el_refresh(); }
static void el_cop_cb(lv_event_t *e)
{
    int i = (int)(intptr_t)lv_event_get_user_data(e);
    bool on = lv_obj_has_state(lv_event_get_target(e), LV_STATE_CHECKED);
    int m = cfg_el_cop_mask();
    m = on ? (m | (1 << i)) : (m & ~(1 << i));
    cfg_set_int(CFG_EL_COP, m & 7);
}
static void el_name_done(const char *t, void *ctx)
{
    int i = (int)(intptr_t)ctx;
    while (*t == ' ') t++;
    cfg_set_str(EL_NAME_KEYS[i], t);   // tyhja = oletusnimi L1..L3
    el_refresh();
}
static void el_name_cb(lv_event_t *e)
{
    int i = (int)(intptr_t)lv_event_get_user_data(e);
    char nm[32], t[48]; cfg_el_name(i, nm, sizeof(nm));
    snprintf(t, sizeof(t), "Kanavan L%d nimi", i + 1);
    ui_text_input(t, nm, 16, el_name_done, (void *)(intptr_t)i);
}

// ---- paivitys ----
static void ota_check_cb(lv_event_t *e) { otap_check(); }
static void ota_inst_do(void *ctx) { otap_install(); }
static void ota_inst_cb(lv_event_t *e) { ui_confirm(IC_DOWNLOAD, "Asenna paneelin päivitys?", "Näyttö sammuu hetkeksi asennuksen ajaksi ja paneeli käynnistyy uudelleen. Jos uusi versio ei käynnisty, edellinen palautuu automaattisesti.", "Asenna", C_BLUE, ota_inst_do, NULL); }
static void hota_check_cb(lv_event_t *e) { hota_check(); }
static void hota_inst_do(void *ctx) { hota_install(); }
static void hota_inst_cb(lv_event_t *e) { ui_confirm(IC_CHIP, "Päivitä Heltec?", "Heltecin lukemat katkeavat päivityksen ajaksi (noin 1–2 min). Älä katkaise virtaa. Heltec käynnistyy itse uudelleen.", "Päivitä Heltec", C_BLUE, hota_inst_do, NULL); }

static void restart_do(void *ctx) { ui_be_restart(); }
static void restart_cb(lv_event_t *e) { ui_confirm(LV_SYMBOL_REFRESH, "Käynnistä paneeli uudelleen?", "Paneeli käynnistyy noin 20 sekunnissa.", "Käynnistä", C_RED, restart_do, NULL); }

void ui_page_settings_build(lv_obj_t *tile)
{
    s_cont = lv_obj_create(tile);
    lv_obj_remove_style_all(s_cont);
    lv_obj_set_size(s_cont, 976, 472);
    lv_obj_set_flex_flow(s_cont, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_style_pad_row(s_cont, 14, 0);
    lv_obj_set_style_pad_bottom(s_cont, 20, 0);
    lv_obj_add_flag(s_cont, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_scroll_dir(s_cont, LV_DIR_VER);
    lv_obj_set_scrollbar_mode(s_cont, LV_SCROLLBAR_MODE_OFF);

    lv_obj_t *c = sec(LV_SYMBOL_WIFI "  Wi-Fi");
    s_wifi_st = wrap_lbl(c, "", F20, C_DIM);
    lv_obj_t *r = row(c);
    btn(r, LV_SYMBOL_REFRESH "  Wi-Fi-haku ja yhdistys", C_BLUE, wifi_open_cb, 380);

    c = sec(IC_USER "  Pilvi (Supabase)");
    s_cl_st = wrap_lbl(c, "", F20, C_DIM);
    r = row(c);
    s_cl_acct = ui_label(r, "Tili: –", F20, C_TEXT); lv_obj_set_width(s_cl_acct, 480);
    s_cl_acct_btn = btn(r, "Kirjaudu", C_BLUE, acct_cb, 220);
    r = row(c);
    s_cl_proj = ui_label(r, "Projekti: –", F20, C_TEXT); lv_obj_set_width(s_cl_proj, 480);
    s_cl_proj_btn = btn(r, "Valitse projekti", C_CARD2, proj_open_cb, 220);
    s_cl_hw = wrap_lbl(c, "Laitetunnus: –", F20, C_TEXT);
    wrap_lbl(c, "Tämä tunnus syötetään webissä: Etäseuranta → R1-mittaukset → Keskusyksiköt. Kirjautuminen paneelilla parittaa laitteen samaan tiliin kuin PC- ja tablettisovellus.", F16, C_DIM);
    wrap_lbl(c, "Sähköteho: LoRa-sähkömittari, kaikki virralliset vaiheet (1–3) lasketaan yhteen automaattisesti.", F16, C_DIM);
    wrap_lbl(c, "Sähkökanavat", F16, C_DIM);
    const char *em[2] = {"Yksi kuluttaja", "Erilliset kanavat"};
    ui_segmented(c, em, 2, cfg_el_separate() ? 1 : 0, el_mode_cb, 260);
    s_el_box = ui_flex(c, LV_FLEX_FLOW_COLUMN, 8);
    lv_obj_set_width(s_el_box, lv_pct(100));
    wrap_lbl(s_el_box, "Nimeä kanava napauttamalla. Valitse, mitkä kanavat lasketaan COP-tehoon.", F16, C_DIM);
    for (int i = 0; i < 3; i++) {
        r = row(s_el_box);
        s_el_name_btn[i] = btn(r, "", C_CARD2, NULL, 360);
        lv_obj_add_event_cb(s_el_name_btn[i], el_name_cb, LV_EVENT_CLICKED, (void *)(intptr_t)i);
        s_el_cop_cb[i] = lv_checkbox_create(r);
        lv_checkbox_set_text(s_el_cop_cb[i], "COP");
        lv_obj_set_style_text_font(s_el_cop_cb[i], F20, 0);
        lv_obj_set_style_text_color(s_el_cop_cb[i], C_TEXT, 0);
        if (cfg_el_cop_mask() & (1 << i)) lv_obj_add_state(s_el_cop_cb[i], LV_STATE_CHECKED);
        lv_obj_add_event_cb(s_el_cop_cb[i], el_cop_cb, LV_EVENT_VALUE_CHANGED, (void *)(intptr_t)i);
    }
    el_refresh();

    c = sec(IC_DOWNLOAD "  Paneelin päivitys");
    s_ota_ver = wrap_lbl(c, "", F20, C_TEXT);
    s_ota_msg = wrap_lbl(c, "", F20, C_DIM);
    s_ota_bar = bar(c);
    r = row(c);
    s_ota_btn_check = btn(r, "Hae päivitykset", C_BLUE, ota_check_cb, 260);
    s_ota_btn_inst = btn(r, "Asenna", C_GREEN, ota_inst_cb, 220);

    c = sec(IC_CHIP "  Heltecin päivitys");
    s_hota_ver = wrap_lbl(c, "", F20, C_TEXT);
    s_hota_msg = wrap_lbl(c, "", F20, C_DIM);
    s_hota_bar = bar(c);
    r = row(c);
    s_hota_btn_check = btn(r, "Hae Heltec-päivitys", C_BLUE, hota_check_cb, 300);
    s_hota_btn_inst = btn(r, "Päivitä Heltec", C_GREEN, hota_inst_cb, 240);

    c = sec(IC_INFO "  Tiedot");
    for (int i = 0; i < NINFO; i++) {
        r = row(c);
        lv_obj_t *n = ui_label(r, INFO_NAMES[i], F20, C_DIM); lv_obj_set_width(n, 330);
        s_info[i] = ui_label(r, "–", F20, C_TEXT); lv_label_set_long_mode(s_info[i], LV_LABEL_LONG_WRAP); lv_obj_set_width(s_info[i], 560);
    }
    c = sec(LV_SYMBOL_REFRESH "  Uudelleenkäynnistys");
    r = row(c);
    btn(r, "Käynnistä paneeli uudelleen", C_RED, restart_cb, 360);
}

static void set_btn(lv_obj_t *b, bool en)
{
    if (en) lv_obj_remove_state(b, LV_STATE_DISABLED); else lv_obj_add_state(b, LV_STATE_DISABLED);
}
static void set_bar(lv_obj_t *b, bool show, int pct)
{
    if (show) { lv_obj_remove_flag(b, LV_OBJ_FLAG_HIDDEN); lv_bar_set_value(b, pct, LV_ANIM_OFF); } else lv_obj_add_flag(b, LV_OBJ_FLAG_HIDDEN);
}

void ui_page_settings_tick(void)
{
    proj_poll();
    char b[200];
    app_state_t st; app_state_get(&st);
    if (st.wifi == WIFI_ST_CONNECTED) { snprintf(b, sizeof(b), "Yhdistetty: %s · IP %s · signaali %d dBm", st.ssid, st.ip, st.rssi); ui_set_color(s_wifi_st, C_GREEN); }
    else if (st.wifi == WIFI_ST_CONNECTING) { snprintf(b, sizeof(b), "Yhdistetään verkkoon %s…", st.ssid); ui_set_color(s_wifi_st, C_ORANGE); }
    else if (st.wifi == WIFI_ST_FAILED) { snprintf(b, sizeof(b), "Yhteys epäonnistui (verkko %s) – yritetään uudelleen taustalla. Tarkista salasana Wi-Fi-haussa.", st.ssid); ui_set_color(s_wifi_st, C_RED); }
    else { snprintf(b, sizeof(b), "Ei Wi-Fi-verkkoa asetettu. Paina 'Wi-Fi-haku ja yhdistys'. Ilman verkkoa paneeli näyttää Heltecin raakamittarit."); ui_set_color(s_wifi_st, C_ORANGE); }
    ui_set_text(s_wifi_st, b);

    cl_status_t cs; cloud_status(&cs);
    ui_set_text(s_cl_st, cs.msg);
    ui_set_color(s_cl_st, cs.state == CL_OK ? C_GREEN : cs.state == CL_ERROR ? C_RED : cs.state == CL_NEED_PROJECT ? C_DIM : C_ORANGE);
    bool logged = cs.email[0] && cs.state != CL_NEED_LOGIN && cs.state != CL_NO_WIFI && cs.state != CL_NO_TIME;
    snprintf(b, sizeof(b), "Tili: %s", cs.email[0] ? cs.email : "ei kirjautunut"); ui_set_text(s_cl_acct, b);
    ui_set_text(ui_btn_label(s_cl_acct_btn), logged ? "Kirjaudu ulos" : "Kirjaudu");
    if (cs.project[0]) { snprintf(b, sizeof(b), "Projekti: %s", cs.project); ui_set_color(s_cl_proj, C_TEXT); }
    else { snprintf(b, sizeof(b), "Projekti: ei valittu  ·  valitse pilvianalyysiä varten (mittaus toimii ilman)"); ui_set_color(s_cl_proj, C_DIM); }
    ui_set_text(s_cl_proj, b);
    snprintf(b, sizeof(b), "Laitetunnus: %s", cs.hw_id[0] ? cs.hw_id : "–");
    ui_set_text(s_cl_hw, b);

    otap_status_t os; otap_status(&os);
    snprintf(b, sizeof(b), "Versio %s (%s, osio %s)%s%s", os.current, os.variant, os.slot, os.new_version[0] ? "  ·  saatavilla: " : "", os.new_version);
    ui_set_text(s_ota_ver, b);
    snprintf(b, sizeof(b), "%s%s%s", os.phase == OTAP_IDLE ? "Ei haettu vielä." : os.msg, os.pending_verify ? "  (uusi versio odottaa vahvistusta)" : "", os.phase == OTAP_AVAILABLE && os.notes[0] ? "\n" : "");
    if (os.phase == OTAP_AVAILABLE && os.notes[0]) strlcat(b, os.notes, sizeof(b));
    ui_set_text(s_ota_msg, b);
    ui_set_color(s_ota_msg, os.phase == OTAP_ERROR ? C_RED : os.phase == OTAP_AVAILABLE ? C_GREEN : C_DIM);
    bool oborn = os.phase == OTAP_CHECKING || os.phase == OTAP_DOWNLOADING || os.phase == OTAP_VERIFYING || os.phase == OTAP_WRITING || os.phase == OTAP_REBOOT;
    set_bar(s_ota_bar, os.phase == OTAP_DOWNLOADING, os.pct);
    set_btn(s_ota_btn_check, !oborn); set_btn(s_ota_btn_inst, os.phase == OTAP_AVAILABLE);

    hota_status_t hs; hota_status(&hs);
    heltec_t raw, shown; uint32_t age; link_state_t ls = heltec_snapshot(&raw, &shown, &age);
    snprintf(b, sizeof(b), "Heltecin versio: %s%s%s", raw.fw[0] ? raw.fw : "tuntematon (ei yhteyttä)", hs.available[0] ? "  ·  saatavilla: " : "", hs.available);
    ui_set_text(s_hota_ver, b);
    snprintf(b, sizeof(b), "%s", hs.phase == HOTA_IDLE ? (ls == LINK_OK ? "Ei haettu vielä." : "Heltec ei ole yhteydessä – päivitys vaatii Heltec-yhteyden.") : hs.msg);
    ui_set_text(s_hota_msg, b);
    ui_set_color(s_hota_msg, hs.phase == HOTA_ERROR ? C_RED : hs.phase == HOTA_AVAILABLE || hs.phase == HOTA_DONE ? C_GREEN : C_DIM);
    bool hbusy = hs.phase == HOTA_CHECKING || hs.phase == HOTA_DOWNLOADING || hs.phase == HOTA_SENDING;
    set_bar(s_hota_bar, hs.phase == HOTA_DOWNLOADING || hs.phase == HOTA_SENDING, hs.pct);
    set_btn(s_hota_btn_check, !hbusy && ls == LINK_OK); set_btn(s_hota_btn_inst, hs.phase == HOTA_AVAILABLE);

    sysinfo_t si; sysinfo_get(&si);
    char t[48];
    ui_set_text(s_info[0], si.fw); ui_set_text(s_info[1], si.built); ui_set_text(s_info[2], si.lcd); ui_set_text(s_info[3], si.chip);
    snprintf(b, sizeof(b), "%s / %s", si.hosted_host[0] ? si.hosted_host : "?", si.hosted_slave[0] ? si.hosted_slave : "?"); ui_set_text(s_info[4], b);
    ui_set_text(s_info[5], si.hw_id);
    fmt_uptime(t, sizeof(t), si.uptime_s); ui_set_text(s_info[6], t);
    rr_t rr = sv_boot_reason();
    ui_set_text(s_info[7], rr_text(rr)); ui_set_color(s_info[7], rr_is_fault(rr) ? C_RED : C_TEXT);
    snprintf(b, sizeof(b), "%d", sv_wdt_resets()); ui_set_text(s_info[8], b); ui_set_color(s_info[8], sv_wdt_resets() > 0 ? C_ORANGE : C_TEXT);
    snprintf(b, sizeof(b), "%u kB / %u kB", (unsigned)(si.heap_int / 1024), (unsigned)(si.heap_psram / 1024)); ui_set_text(s_info[9], b);
    if (st.wifi == WIFI_ST_CONNECTED) snprintf(b, sizeof(b), "%d dBm", st.rssi); else snprintf(b, sizeof(b), "–");
    ui_set_text(s_info[10], b);
    ui_set_text(s_info[11], raw.fw[0] ? raw.fw : "–");
    if (raw.wdt_resets >= 0) snprintf(b, sizeof(b), "%d / %d", raw.wdt_resets, raw.brownouts); else snprintf(b, sizeof(b), "–");
    ui_set_text(s_info[12], b);
    ui_set_text(s_info[13], raw.reset_reason[0] ? raw.reset_reason : "–");
}
