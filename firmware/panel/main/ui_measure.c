// Sivu 1: MITTAUS - tehot ja COP, paineet, lampotilat. Sahkomittarin (LoRa) vaihetaulu on Anturit-sivun popupissa.
#include "ui_common.h"
#include "ui_fmt.h"
#include "heltec.h"
#include "cloud.h"
#include "cfg.h"
#include "supervisor.h"
#include "payload.h"
#include <stdio.h>
#include <string.h>

#define CW 976
static lv_obj_t *s_pw_val, *s_pw_sub, *s_kw_title, *s_kw_val, *s_kw_sub, *s_cop_val, *s_cop_sub;
static lv_obj_t *s_chip_h, *s_chip_s, *s_chip_c, *s_alarm, *s_alarm_lbl;
static lv_obj_t *s_p_val[2], *s_p_st[2];
static lv_obj_t *s_t_name[8], *s_t_val[8];
static lv_obj_t *s_pw_card, *s_pw_ch[3];   // erilliset kanavat: yksi rivi per kanava

static lv_obj_t *big_card(lv_obj_t *p, int x, int w, const char *title, lv_obj_t **val, lv_obj_t **sub, lv_obj_t **title_lbl)
{
    lv_obj_t *c = ui_mk_card(p, x, 0, w, 116);
    lv_obj_t *t = ui_mk_lbl(c, title, F16, C_DIM, 0, 0);
    if (title_lbl) *title_lbl = t;
    *val = ui_mk_lbl(c, "–", F48, C_TEXT, 0, 18);
    *sub = ui_mk_lbl(c, "", F16, C_DIM, 0, 76);
    return c;
}


void ui_page_measure_build(lv_obj_t *tile)
{
    s_pw_card = big_card(tile, 0, 232, "SÄHKÖTEHO", &s_pw_val, &s_pw_sub, NULL);
    for (int i = 0; i < 3; i++) {   // erilliset kanavat (piilossa tilassa "yksi kuluttaja")
        s_pw_ch[i] = ui_mk_lbl(s_pw_card, "", F16, C_TEXT, 0, 22 + i * 20);
        lv_obj_set_width(s_pw_ch[i], 204);
        lv_label_set_long_mode(s_pw_ch[i], LV_LABEL_LONG_DOT);
        lv_obj_add_flag(s_pw_ch[i], LV_OBJ_FLAG_HIDDEN);
    }
    big_card(tile, 248, 232, "LÄMMITYSTEHO", &s_kw_val, &s_kw_sub, &s_kw_title);
    big_card(tile, 496, 232, "COP", &s_cop_val, &s_cop_sub, NULL);
    lv_obj_t *c = ui_mk_card(tile, 744, 0, 232, 116);
    s_chip_h = ui_mk_lbl(c, "Heltec: –", F20, C_DIM, 0, 0);
    s_chip_s = ui_mk_lbl(c, "Sähkö: –", F20, C_DIM, 0, 28);
    s_chip_c = ui_mk_lbl(c, "Pilvi: –", F20, C_DIM, 0, 56);

    // Punainen halytyskaista (piilossa kun yhteys OK). Peittaa teho-korttien ylareunan vain halyttaessa.
    s_alarm = lv_obj_create(tile);
    lv_obj_remove_style_all(s_alarm);
    lv_obj_set_size(s_alarm, CW, 52);
    lv_obj_set_pos(s_alarm, 0, 0);
    lv_obj_set_style_bg_color(s_alarm, C_RED, 0);
    lv_obj_set_style_bg_opa(s_alarm, LV_OPA_COVER, 0);
    lv_obj_set_style_radius(s_alarm, 8, 0);
    lv_obj_remove_flag(s_alarm, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_add_flag(s_alarm, LV_OBJ_FLAG_HIDDEN);
    s_alarm_lbl = ui_mk_lbl(s_alarm, "Heltec ei vastaa", F24, C_TEXT, 16, 10);

    // Sahkokortti poistettu: vapaa korkeus nimille (F16 rivikorkeus 20). Nimi enintään 4 riviä
    // kiinteässä 80 px tilassa, luku F32 sen alapuolella (y+88) — teksti ei peitä lukemaa.
    c = ui_mk_card(tile, 0, 124, 300, 360);
    ui_mk_lbl(c, "PAINEET (bar, ylipaine)", F16, C_DIM, 0, 0);
    const char *pn[2] = {"P1", "P2"};   // 0.1.18: tunnukset
    for (int i = 0; i < 2; i++) {
        int x = i * 136;
        ui_mk_lbl(c, pn[i], F16, C_DIM, x, 26);
        s_p_val[i] = ui_mk_lbl(c, "–", F48, C_TEXT, x, 50);
        s_p_st[i] = ui_mk_lbl(c, "", F20, C_DIM, x, 108);
    }
    c = ui_mk_card(tile, 316, 124, 660, 360);
    ui_mk_lbl(c, "LÄMPÖTILAT (°C)", F16, C_DIM, 0, 0);
    for (int i = 0; i < 8; i++) {
        int x = (i % 4) * 160, y = 28 + (i / 4) * 150;
        s_t_name[i] = ui_mk_lbl(c, "", F16, C_DIM, x, y);
        lv_obj_set_size(s_t_name[i], 152, 80);   // 4 × 20 px, ylimenevä leikataan
        lv_label_set_long_mode(s_t_name[i], LV_LABEL_LONG_WRAP);
        s_t_val[i] = ui_mk_lbl(c, "–", F32, C_TEXT, x, y + 88);
    }
}

static void put(lv_obj_t *l, float v, int dec) { char b[24]; fmt_num(b, sizeof(b), v, dec); ui_set_text(l, b); }

void ui_page_measure_tick(void)
{
    heltec_t raw, h; uint32_t age;
    link_state_t ls = heltec_snapshot(&raw, &h, &age);
    cl_status_t cs; cloud_status(&cs);
    cl_assess_t as; bool have_as = cloud_assess(&as) && as.age_s < 60;   // vanhaa analyysia ei nayteta tuoreena
    pw_state_t ss = pw_state(&h, ls);

    // sahkoteho: LoRa-sahkomittarin luku = kaikkien virrallisten vaiheiden summa (1..3 vaihetta)
    bool el_sep = cfg_el_separate();
    payload_cfg_t epc = {.el_separate = el_sep, .el_cop_mask = cfg_el_cop_mask()};
    float pw = payload_electrical_cop_w(&h, &epc);   // erilliset kanavat: COP:iin valittujen kanavien summa
    char b[40];
    // erilliset kanavat: kanavat nimineen omina riveinaan, iso lukema ja vaiheluettelo piiloon
    for (int i = 0; i < 3; i++) {
        if (!el_sep) { lv_obj_add_flag(s_pw_ch[i], LV_OBJ_FLAG_HIDDEN); continue; }
        lv_obj_remove_flag(s_pw_ch[i], LV_OBJ_FLAG_HIDDEN);
        char nm[32], w[16], line[64]; cfg_el_name(i, nm, sizeof(nm));
        bool on = h.has_pw && h.pw.ok && h.pw.l[i].on;
        if (on) fmt_num(w, sizeof(w), h.pw.l[i].w, 0); else snprintf(w, sizeof(w), "–");
        bool cop = epc.el_cop_mask & (1 << i);
        snprintf(line, sizeof(line), "%s%s  %s%s", cop ? "" : "(", nm, w, on ? " W" : "");
        if (!cop) strlcat(line, ")", sizeof(line));   // suluissa = ei mukana COP-tehossa
        ui_set_text(s_pw_ch[i], line);
        ui_set_color(s_pw_ch[i], on && cop ? C_TEXT : C_FAINT);
    }
    if (el_sep) { lv_obj_add_flag(s_pw_val, LV_OBJ_FLAG_HIDDEN); lv_obj_add_flag(s_pw_sub, LV_OBJ_FLAG_HIDDEN); }
    else { lv_obj_remove_flag(s_pw_val, LV_OBJ_FLAG_HIDDEN); lv_obj_remove_flag(s_pw_sub, LV_OBJ_FLAG_HIDDEN); }
    if (isnan(pw)) { ui_set_text(s_pw_val, "–"); }
    else if (pw >= 1000) { fmt_num(b, sizeof(b), pw / 1000.0f, 2); strlcat(b, " kW", sizeof(b)); ui_set_text(s_pw_val, b); }
    else { fmt_num(b, sizeof(b), pw, 0); strlcat(b, " W", sizeof(b)); ui_set_text(s_pw_val, b); }
    { char ph[16] = ""; for (int i = 0; i < 3; i++) if (h.has_pw && h.pw.l[i].on) { if (ph[0]) strlcat(ph, "+", sizeof(ph)); strlcat(ph, (const char *[]){"L1", "L2", "L3"}[i], sizeof(ph)); }
      snprintf(b, sizeof(b), "%s", ph[0] ? ph : "–"); }
    ui_set_text(s_pw_sub, isnan(pw) ? (ss == PWS_FAIL ? "sähkömittari ei lue" : "ei lukemaa") : b);
    ui_set_color(s_pw_sub, isnan(pw) && ss == PWS_FAIL ? C_RED : C_DIM);

    char eq[24]; eq[0] = 0; cfg_get_str(CFG_PROJ_EQ, eq, sizeof(eq));
    // Tila palvelimen laskennasta (projektin asetukset / tunnistus), ei nayton asetuksesta.
    bool heating = have_as ? assess_heating(&as, eq) : true;
    // 0.1.18: lampotilat vain tunnuksilla, laitetyypista riippumatta (jarjestys: t_suction, t_discharge, t_expansion,
    // t_liquid, t_evap_in, t_evap_out, t_cond_in, t_cond_out)
    static const char *const ids[8] = {"T1", "T4", "T2", "T3", "T5", "T6", "T7", "T8"};
    for (int i = 0; i < 8; i++) ui_set_text(s_t_name[i], ids[i]);
    ui_set_text(s_kw_title, heating ? "LÄMMITYSTEHO" : "JÄÄHDYTYSTEHO");
    float kw = have_as ? (heating ? as.heating_kw : as.cooling_kw) : NAN;
    if (isnan(kw)) { ui_set_text(s_kw_val, "–"); ui_set_text(s_kw_sub, have_as ? "palvelin: ei arvoa" : "vaatii pilviyhteyden"); }
    else { fmt_num(b, sizeof(b), kw, 2); strlcat(b, " kW", sizeof(b)); ui_set_text(s_kw_val, b); ui_set_text(s_kw_sub, as.estimated ? "palvelin · ARVIO" : "palvelin"); }
    if (have_as && !isnan(as.cop)) { fmt_num(b, sizeof(b), as.cop, 2); ui_set_text(s_cop_val, b); ui_set_text(s_cop_sub, as.estimated ? "arvio (ilmavirta ARVIO)" : "mitattu"); }
    else { ui_set_text(s_cop_val, "–"); ui_set_text(s_cop_sub, have_as ? "palvelin: ei arvoa" : "vaatii pilviyhteyden"); }

    bool alarm = link_show_alarm(ls, sv_uptime_s() * 1000u);
    if (alarm) { ui_set_text(s_chip_h, link_alarm_text()); ui_set_color(s_chip_h, C_RED); }
    else { ui_set_text(s_chip_h, link_text(ls)); ui_set_color(s_chip_h, ls == LINK_OK ? C_GREEN : C_DIM); }
    if (alarm) lv_obj_remove_flag(s_alarm, LV_OBJ_FLAG_HIDDEN);
    else lv_obj_add_flag(s_alarm, LV_OBJ_FLAG_HIDDEN);
    ui_set_text(s_chip_s, pw_text(ss));
    ui_set_color(s_chip_s, ss == PWS_OK ? C_GREEN : ss == PWS_OLD ? C_ORANGE : ss == PWS_FAIL ? C_RED : C_DIM);
    const char *ct = cs.state == CL_OK ? "Pilvi: OK" : cs.state == CL_NO_WIFI ? "Pilvi: ei verkkoa" : cs.state == CL_NEED_LOGIN ? "Pilvi: ei kirjautunut" :
                     cs.state == CL_NEED_PROJECT ? "Pilvi: –" : cs.state == CL_ERROR ? "Pilvi: virhe" : "Pilvi: …";
    ui_set_text(s_chip_c, ct);
    ui_set_color(s_chip_c, cs.state == CL_OK ? C_GREEN : cs.state == CL_ERROR ? C_RED : C_DIM);
    // paineet: irti (~0 V) harmaana 'ei kytketty'; selva vika punaisena
    float pv[2] = {h.p_low, h.p_high}; float ratio[2] = {h.ratio_low, h.ratio_high}; int fl[2] = {h.fault_low, h.fault_high};
    for (int i = 0; i < 2; i++) {
        const char *st; lv_color_t col;
        pres_st_t ps = pressure_state(fl[i], h.fault_supply, ratio[i], h.v_supply);
        if (ls == LINK_LOST || ls == LINK_NEVER) { st = "ei dataa"; col = C_DIM; put(s_p_val[i], NAN, 2); }
        else if (ps == PRES_OPEN) { st = pressure_text(ps); col = C_DIM; put(s_p_val[i], NAN, 2); }
        else if (ps == PRES_FAULT || ps == PRES_SUPPLY) { st = pressure_text(ps); col = C_RED; put(s_p_val[i], NAN, 2); }
        else if (isnan(pv[i])) { st = "ei arvoa"; col = C_ORANGE; put(s_p_val[i], NAN, 2); }
        else { st = "OK"; col = C_GREEN; put(s_p_val[i], pv[i], 2); }
        ui_set_text(s_p_st[i], st); ui_set_color(s_p_st[i], col);
    }
    float tv[8] = {h.t_suction, h.t_discharge, h.t_expansion, h.t_liquid, h.t_evap_in, h.t_evap_out, h.t_cond_in, h.t_cond_out};
    for (int i = 0; i < 8; i++) { put(s_t_val[i], tv[i], 1); ui_set_color(s_t_val[i], isnan(tv[i]) ? C_FAINT : C_TEXT); }
}
