// Sivu 3: YHDISTETYT ANTURIT - Heltec UART, paineanturit, PT1000, LoRa-solmut, LoRa-sahkomittari (tila, ika, vaiheet)
#include "ui_common.h"
#include "ui_fmt.h"
#include "heltec.h"
#include "cfg.h"
#include <stdio.h>
#include <string.h>

typedef struct { lv_obj_t *dot, *val; } row_t;
static row_t r_link, r_fw, r_up, r_rst, r_wdt, r_ap, r_rx;
static row_t r_adc, r_pl, r_ph, r_vs;
static row_t r_t[4];
static row_t r_lc, r_le;
static row_t r_sip, r_sst, r_sage, r_sch;
static lv_obj_t *s_sh_pop, *s_sh_state, *s_sh_total, *s_sh_cell[3][3], *s_sh_hdr[3];

static void sh_pop_close(lv_event_t *e)
{
    LV_UNUSED(e);
    if (s_sh_pop) lv_obj_add_flag(s_sh_pop, LV_OBJ_FLAG_HIDDEN);
}
static void sh_pop_open(lv_event_t *e)
{
    LV_UNUSED(e);
    if (s_sh_pop) lv_obj_remove_flag(s_sh_pop, LV_OBJ_FLAG_HIDDEN);
}
void ui_page_sensors_hide_pw(void)
{
    if (s_sh_pop) lv_obj_add_flag(s_sh_pop, LV_OBJ_FLAG_HIDDEN);
}

static row_t mk_row(lv_obj_t *card, const char *label, int y)
{
    row_t r;
    r.dot = lv_obj_create(card);
    lv_obj_remove_style_all(r.dot);
    lv_obj_set_size(r.dot, 14, 14); lv_obj_set_style_radius(r.dot, 7, 0);
    lv_obj_set_style_bg_opa(r.dot, LV_OPA_COVER, 0); lv_obj_set_style_bg_color(r.dot, C_FAINT, 0);
    lv_obj_set_pos(r.dot, 0, y + 7);
    ui_mk_lbl(card, label, F20, C_TEXT, 26, y);
    r.val = ui_mk_lbl(card, "–", F20, C_DIM, 0, y);
    lv_obj_set_width(r.val, 250);
    lv_obj_set_style_text_align(r.val, LV_TEXT_ALIGN_RIGHT, 0);
    lv_obj_set_pos(r.val, 202, y);
    return r;
}
static void set(row_t *r, const char *txt, lv_color_t col)
{
    ui_set_text(r->val, txt);
    lv_obj_set_style_bg_color(r->dot, col, 0);
}
#define CGOOD C_GREEN
#define CBAD C_RED
#define CNA C_FAINT

void ui_page_sensors_build(lv_obj_t *tile)
{
    lv_obj_t *a = ui_mk_card(tile, 0, 0, 480, 228);
    ui_mk_lbl(a, "HELTEC (UART)", F16, C_DIM, 0, 0);
    r_link = mk_row(a, "Yhteys", 22); r_fw = mk_row(a, "Firmware", 50); r_up = mk_row(a, "Käynnissä", 78);
    r_rst = mk_row(a, "Edellinen reset", 106); r_wdt = mk_row(a, "Vahtikoira / brownout", 134); r_ap = mk_row(a, "Wi-Fi-AP:n laitteet", 162);
    lv_obj_t *b = ui_mk_card(tile, 0, 238, 480, 234);
    ui_mk_lbl(b, "PAINEANTURIT (Carel)", F16, C_DIM, 0, 0);
    r_adc = mk_row(b, "ADC (ADS1015)", 22); r_pl = mk_row(b, "P1", 50); r_ph = mk_row(b, "P2", 78); r_vs = mk_row(b, "Syöttöjännite", 106);
    r_rx = mk_row(b, "UART-rivit / huonot", 134);

    lv_obj_t *c = ui_mk_card(tile, 496, 0, 480, 190);
    ui_mk_lbl(c, "PT1000-ANTURIT", F16, C_DIM, 0, 0);
    // 0.1.18: tunnukset; jarjestys t_suction, t_discharge, t_expansion, t_liquid
    const char *tn[4] = {"T1", "T4", "T2", "T3"};
    for (int i = 0; i < 4; i++) r_t[i] = mk_row(c, tn[i], 22 + i * 28);
    lv_obj_t *d = ui_mk_card(tile, 496, 200, 480, 108);
    ui_mk_lbl(d, "LoRa-SOLMUT", F16, C_DIM, 0, 0);
    r_lc = mk_row(d, "T7/T8", 22); r_le = mk_row(d, "T5/T6", 50);   // 0.1.18: lauhdesolmu = T7/T8, keruusolmu = T5/T6
    lv_obj_t *e = ui_mk_card(tile, 496, 318, 480, 154);
    ui_mk_lbl(e, "SÄHKÖMITTARI (LoRa)", F16, C_DIM, 0, 0);
    r_sip = mk_row(e, "Virralliset vaiheet", 22); r_sst = mk_row(e, "Tila", 50); r_sage = mk_row(e, "Luvun ikä", 78); r_sch = mk_row(e, "Yhteensä", 106);
    lv_obj_add_flag(e, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_add_event_cb(e, sh_pop_open, LV_EVENT_CLICKED, NULL);

    // Vaihetaulu: napauta sahkomittarikorttia avataksesi, taustaa sulkeaksesi.
    s_sh_pop = lv_obj_create(lv_layer_top());
    lv_obj_remove_style_all(s_sh_pop);
    lv_obj_set_size(s_sh_pop, UI_W, UI_H);
    lv_obj_set_style_bg_color(s_sh_pop, lv_color_black(), 0);
    lv_obj_set_style_bg_opa(s_sh_pop, LV_OPA_70, 0);
    lv_obj_add_flag(s_sh_pop, LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_HIDDEN);
    lv_obj_remove_flag(s_sh_pop, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_add_event_cb(s_sh_pop, sh_pop_close, LV_EVENT_CLICKED, NULL);
    lv_obj_t *box = ui_mk_card(s_sh_pop, 0, 0, 900, 280);
    lv_obj_center(box);
    lv_obj_add_flag(box, LV_OBJ_FLAG_CLICKABLE);   // ei sulje, kun taulukkoa napautetaan
    ui_mk_lbl(box, "SÄHKÖMITTARI (LoRa)", F16, C_DIM, 0, 0);
    s_sh_state = ui_mk_lbl(box, "", F20, C_DIM, 210, -2);
    s_sh_total = ui_mk_lbl(box, "Yhteensä –", F24, C_TEXT, 0, -4);
    lv_obj_set_width(s_sh_total, 300);
    lv_obj_align(s_sh_total, LV_ALIGN_TOP_RIGHT, 0, -4);
    lv_obj_set_style_text_align(s_sh_total, LV_TEXT_ALIGN_RIGHT, 0);
    const char *rows[3] = {"Jännite V", "Virta A", "Teho W"};
    for (int r = 0; r < 3; r++) ui_mk_lbl(box, rows[r], F20, C_DIM, 0, 56 + r * 48);
    for (int k = 0; k < 3; k++) {
        char b[8]; snprintf(b, sizeof(b), "L%d", k + 1);
        s_sh_hdr[k] = ui_mk_lbl(box, b, F20, C_DIM, 200 + k * 220, 26);
        lv_obj_set_width(s_sh_hdr[k], 210);
        lv_label_set_long_mode(s_sh_hdr[k], LV_LABEL_LONG_DOT);
        for (int r = 0; r < 3; r++) s_sh_cell[r][k] = ui_mk_lbl(box, "–", F32, C_TEXT, 200 + k * 220, 56 + r * 48);
    }
}

static void sec_age(char *out, size_t n, int32_t ms) { if (ms < 0) snprintf(out, n, "ei koskaan / yli 30 s"); else snprintf(out, n, "%ld,%ld s", (long)(ms / 1000), (long)((ms % 1000) / 100)); }

void ui_page_sensors_tick(void)
{
    heltec_t raw, h; uint32_t age;
    link_state_t ls = heltec_snapshot(&raw, &h, &age);
    heltec_stats_t st; heltec_stats(&st);
    char b[64], t1[16], t2[16];
    // Heltec
    snprintf(b, sizeof(b), "%s", ls == LINK_OK ? "OK" : ls == LINK_SLOW ? "ei vastaa" : ls == LINK_LOST ? "ei dataa" : "ei vielä dataa");
    if (ls != LINK_NEVER) { char a[16]; fmt_age(a, sizeof(a), age / 1000); snprintf(b + strlen(b), sizeof(b) - strlen(b), " (%s sitten)", a); }
    set(&r_link, b, ls == LINK_OK ? CGOOD : ls == LINK_SLOW ? C_ORANGE : ls == LINK_NEVER ? CNA : CBAD);
    snprintf(b, sizeof(b), "%s%s%s", raw.fw[0] ? raw.fw : "–", raw.ota_state[0] ? " · " : "", !strcmp(raw.ota_state, "valid") ? "vahvistettu" : !strcmp(raw.ota_state, "pending") ? "vahvistus kesken" : raw.ota_state);
    set(&r_fw, b, !raw.fw[0] ? CNA : !strcmp(raw.ota_state, "pending") ? C_ORANGE : CGOOD);
    if (raw.uptime_s >= 0) { fmt_uptime(b, sizeof(b), (uint32_t)raw.uptime_s); set(&r_up, b, ls == LINK_OK ? CGOOD : CNA); } else set(&r_up, "–", CNA);
    set(&r_rst, raw.reset_reason[0] ? raw.reset_reason : "–", raw.reset_reason[0] ? (!strcmp(raw.reset_reason, "poweron") || !strcmp(raw.reset_reason, "sw") ? CGOOD : C_ORANGE) : CNA);
    if (raw.wdt_resets >= 0) { snprintf(b, sizeof(b), "%d / %d", raw.wdt_resets, raw.brownouts); set(&r_wdt, b, raw.wdt_resets + raw.brownouts > 0 ? C_ORANGE : CGOOD); } else set(&r_wdt, "–", CNA);
    if (raw.ap_clients >= 0) { snprintf(b, sizeof(b), "%d", raw.ap_clients); set(&r_ap, b, raw.ap_clients > 0 ? CGOOD : C_ORANGE); } else set(&r_ap, "–", CNA);
    snprintf(b, sizeof(b), "%lu / %lu", (unsigned long)st.lines, (unsigned long)(st.bad + st.dropped));
    set(&r_rx, b, ls == LINK_OK ? CGOOD : CNA);
    // paineanturit
    set(&r_adc, raw.adc_ok < 0 ? "–" : raw.adc_ok ? "OK" : "ei vastaa", raw.adc_ok < 0 ? CNA : raw.adc_ok ? CGOOD : CBAD);
    float pv[2] = {h.p_low, h.p_high}; float ratio[2] = {h.ratio_low, h.ratio_high}; int fl[2] = {h.fault_low, h.fault_high}; row_t *pr[2] = {&r_pl, &r_ph};
    for (int i = 0; i < 2; i++) {
        pres_st_t ps = pressure_state(fl[i], h.fault_supply, ratio[i], h.v_supply);
        if (ls == LINK_LOST || ls == LINK_NEVER) set(pr[i], "ei dataa", CNA);
        else if (ps == PRES_OPEN) set(pr[i], "ei kytketty", CNA);
        else if (ps == PRES_FAULT || ps == PRES_SUPPLY) set(pr[i], pressure_text(ps), CBAD);
        else { fmt_num(t1, sizeof(t1), pv[i], 2); snprintf(b, sizeof(b), "%s bar", t1); set(pr[i], isnan(pv[i]) ? "ei arvoa" : b, isnan(pv[i]) ? C_ORANGE : CGOOD); }
    }
    fmt_num(t1, sizeof(t1), raw.v_supply, 2); snprintf(b, sizeof(b), "%s V", t1);
    // 0.1.15: punainen vain syottovian halytyksessa (hystereesi 4,0/4,1 V, 3 s) tai yli 5,5 V
    bool vs_ok = !isnan(raw.v_supply) && !supply_alarm_active() && raw.v_supply <= SUPPLY_ALARM_HIGH_V && ls != LINK_LOST && ls != LINK_NEVER;
    set(&r_vs, isnan(h.v_supply) ? "–" : b, isnan(h.v_supply) ? CNA : vs_ok ? CGOOD : CBAD);
    // PT1000
    float tv[4] = {h.t_suction, h.t_discharge, h.t_expansion, h.t_liquid};
    for (int i = 0; i < 4; i++) { fmt_num(t1, sizeof(t1), tv[i], 1); snprintf(b, sizeof(b), "%s °C", t1); set(&r_t[i], isnan(tv[i]) ? (ls == LINK_OK ? "ei lue (irti/vika)" : "ei dataa") : b, isnan(tv[i]) ? (ls == LINK_OK ? CBAD : CNA) : CGOOD); }
    // LoRa
    int32_t la[2] = {raw.lora_cond_age_ms, raw.lora_evap_age_ms}; row_t *lr[2] = {&r_lc, &r_le};
    int cnt[2] = {(!isnan(h.t_cond_in)) + (!isnan(h.t_cond_out)) + (!isnan(h.t_cond_3)) + (!isnan(h.t_cond_4)), (!isnan(h.t_evap_in)) + (!isnan(h.t_evap_out)) + (!isnan(h.t_evap_3)) + (!isnan(h.t_evap_4))};
    for (int i = 0; i < 2; i++) {
        if (ls != LINK_OK && ls != LINK_SLOW) { set(lr[i], "ei dataa", CNA); continue; }
        if (la[i] < 0) { set(lr[i], "ei pakettia (yli 30 s)", CBAD); continue; }
        sec_age(t2, sizeof(t2), la[i]); snprintf(b, sizeof(b), "%d/4 kanavaa · %s", cnt[i], t2);
        set(lr[i], b, la[i] < 15000 ? CGOOD : C_ORANGE);
    }
    // LoRa-sahkomittari: 1..3 virrallista vaihetta, summa vain virrallisista
    pw_state_t ss = pw_state(&h, ls);
    int non = h.has_pw ? h.pw.n_on : 0;
    { char ph[40] = ""; for (int i = 0; i < 3; i++) if (h.has_pw && h.pw.l[i].on) { if (ph[0]) strlcat(ph, " + ", sizeof(ph)); strlcat(ph, (const char *[]){"L1", "L2", "L3"}[i], sizeof(ph)); }
      set(&r_sip, ph[0] ? ph : "–", ph[0] ? CGOOD : CNA); }
    set(&r_sst, ss == PWS_OK ? "OK" : ss == PWS_OLD ? "vanha luku" : ss == PWS_FAIL ? "ei lukemaa / ei virrallista vaihetta" : "ei tietoa", ss == PWS_OK ? CGOOD : ss == PWS_OLD ? C_ORANGE : ss == PWS_FAIL ? CBAD : CNA);
    if (h.has_pw && h.pw.age_ms >= 0) { sec_age(b, sizeof(b), h.pw.age_ms); set(&r_sage, b, h.pw.age_ms < PW_OLD_MS ? CGOOD : C_ORANGE); } else set(&r_sage, "–", CNA);
    if (isnan(h.has_pw ? h.pw.total_w : NAN)) set(&r_sch, "–", CNA);
    else { fmt_num(t1, sizeof(t1), h.pw.total_w, 0); fmt_num(t2, sizeof(t2), h.pw.total_a, 2); snprintf(b, sizeof(b), "%s W · %s A (%d vaihetta)", t1, t2, non); set(&r_sch, b, CGOOD); }

    if (s_sh_pop && !lv_obj_has_flag(s_sh_pop, LV_OBJ_FLAG_HIDDEN)) {
        char nb[40], t[16];
        ui_set_text(s_sh_state, ss == PWS_OK ? LV_SYMBOL_OK "  OK" : ss == PWS_OLD ? "vanha luku" : ss == PWS_FAIL ? "ei vastaa" : "ei tietoa");
        ui_set_color(s_sh_state, ss == PWS_OK ? C_GREEN : ss == PWS_OLD ? C_ORANGE : ss == PWS_FAIL ? C_RED : C_DIM);
        float tot = h.has_pw ? h.pw.total_w : NAN;   // vain virrallisten vaiheiden summa
        if (isnan(tot)) ui_set_text(s_sh_total, "Yhteensä –");
        else { fmt_num(t, sizeof(t), tot, 0); snprintf(nb, sizeof(nb), "Yhteensä %s W", t); ui_set_text(s_sh_total, nb); }
        for (int k = 0; k < 3; k++) {
            const pw_phase_t *ph = &h.pw.l[k];
            fmt_num(t, sizeof(t), ph->v, 1); ui_set_text(s_sh_cell[0][k], t);
            fmt_num(t, sizeof(t), ph->a, 2); ui_set_text(s_sh_cell[1][k], t);
            fmt_num(t, sizeof(t), ph->w, 0); ui_set_text(s_sh_cell[2][k], t);
            bool act = ph->on;
            for (int r = 0; r < 3; r++) ui_set_color(s_sh_cell[r][k], act ? C_TEXT : C_FAINT);
            char nm[32]; snprintf(nm, sizeof(nm), "L%d", k + 1);
            if (cfg_el_separate()) cfg_el_name(k, nm, sizeof(nm));   // erilliset kanavat: kanavan nimi
            snprintf(nb, sizeof(nb), "%s%s", nm, act ? "" : "  (ei kytketty)");
            ui_set_text(s_sh_hdr[k], nb); ui_set_color(s_sh_hdr[k], act ? C_BLUE : C_DIM);
        }
    }
}
