// Sivu 2: ANALYYTIKKO - palvelimen (r1-monitor-assess) analyysi ja ARVIO-arviot
#include "ui_common.h"
#include "ui_fmt.h"
#include "cloud.h"
#include "cfg.h"
#include <stdio.h>
#include <string.h>

static lv_obj_t *s_head, *s_age, *s_kv[6], *s_list, *s_msg;
static uint32_t s_sig;       // muutostunniste: rakenna lista uudelleen vain kun sisalto vaihtuu

void ui_page_analyst_build(lv_obj_t *tile)
{
    lv_obj_t *c = ui_mk_card(tile, 0, 0, 976, 62);
    lv_obj_set_style_pad_all(c, 10, 0);
    s_head = ui_mk_lbl(c, "Projekti: –", F24, C_TEXT, 4, 6);
    s_age = ui_mk_lbl(c, "", F20, C_DIM, 640, 10);
    static const char *k[6] = {"COP", "Teho", "Sähkö", "Tulistus", "Alijäähdytys", "Kyll.lämpö höyr./lauh."};
    int xs[6] = {0, 150, 300, 450, 620, 790};
    int ws[6] = {140, 140, 140, 160, 160, 186};
    for (int i = 0; i < 6; i++) {
        lv_obj_t *cc = ui_mk_card(tile, xs[i], 72, ws[i], 82);
        lv_obj_set_style_pad_all(cc, 10, 0);
        ui_mk_lbl(cc, k[i], F16, C_DIM, 0, 0);
        s_kv[i] = ui_mk_lbl(cc, "–", F32, C_TEXT, 0, 24);
    }
    s_list = lv_obj_create(tile);
    lv_obj_remove_style_all(s_list);
    lv_obj_set_pos(s_list, 0, 164); lv_obj_set_size(s_list, 976, 304);
    lv_obj_set_flex_flow(s_list, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_style_pad_row(s_list, 10, 0);
    lv_obj_add_flag(s_list, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_set_scroll_dir(s_list, LV_DIR_VER);
    lv_obj_set_scrollbar_mode(s_list, LV_SCROLLBAR_MODE_OFF);
    s_msg = NULL;
}

static lv_color_t level_col(const char *lv)
{
    if (!strcmp(lv, "warning") || !strcmp(lv, "error") || !strcmp(lv, "critical")) return C_RED;
    if (!strcmp(lv, "limitation") || !strcmp(lv, "caution")) return C_ORANGE;
    if (!strcmp(lv, "ok") || !strcmp(lv, "good")) return C_GREEN;
    return C_BLUE;
}

static void add_card(const char *title, const char *text, const char *action, lv_color_t col)
{
    lv_obj_t *c = ui_card(s_list);
    lv_obj_set_width(c, lv_pct(100)); lv_obj_set_height(c, LV_SIZE_CONTENT);
    lv_obj_set_style_pad_all(c, 14, 0);
    lv_obj_set_style_border_side(c, LV_BORDER_SIDE_LEFT, 0);
    lv_obj_set_style_border_width(c, 6, 0);
    lv_obj_set_style_border_color(c, col, 0);
    lv_obj_set_flex_flow(c, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_style_pad_row(c, 4, 0);
    lv_obj_t *t = ui_label(c, title, F24, C_TEXT); lv_label_set_long_mode(t, LV_LABEL_LONG_WRAP); lv_obj_set_width(t, lv_pct(100));
    if (text && text[0]) { lv_obj_t *l = ui_label(c, text, F20, C_DIM); lv_label_set_long_mode(l, LV_LABEL_LONG_WRAP); lv_obj_set_width(l, lv_pct(100)); }
    if (action && action[0]) {
        char b[200]; snprintf(b, sizeof(b), "Toimenpide: %s", action);
        lv_obj_t *l = ui_label(c, b, F20, C_TEXT); lv_label_set_long_mode(l, LV_LABEL_LONG_WRAP); lv_obj_set_width(l, lv_pct(100));
    }
}

static uint32_t sig_of(const cl_assess_t *a, int state)
{
    uint32_t h = 2166136261u ^ (uint32_t)state;
    const char *p = (const char *)a->recorded_at; for (; *p; p++) h = (h ^ (uint8_t)*p) * 16777619u;
    h = (h ^ (uint32_t)a->n) * 16777619u;
    for (int i = 0; i < a->n; i++) for (p = a->it[i].title; *p; p++) h = (h ^ (uint8_t)*p) * 16777619u;
    return h;
}

void ui_page_analyst_tick(void)
{
    cl_status_t cs; cloud_status(&cs);
    cl_assess_t *a = lv_malloc(sizeof(*a));
    if (!a) return;
    bool have = cloud_assess(a);
    char b[96];
    snprintf(b, sizeof(b), "Projekti: %s", cs.project[0] ? cs.project : "–");
    ui_set_text(s_head, b);
    if (have) {
        char ag[16]; fmt_age(ag, sizeof(ag), a->age_s);
        snprintf(b, sizeof(b), "päivitetty %s sitten", ag);
        ui_set_text(s_age, a->age_s > 60 ? "vanha – ei päivity" : b);
        ui_set_color(s_age, a->age_s > 60 ? C_ORANGE : C_DIM);
    } else ui_set_text(s_age, "ei analyysia");
    char eq[24]; eq[0] = 0; cfg_get_str(CFG_PROJ_EQ, eq, sizeof(eq));
    bool heating = have ? assess_heating(a, eq) : true;
    char t[24];
    float v[6] = {have ? a->cop : NAN, have ? (heating ? a->heating_kw : a->cooling_kw) : NAN, have ? a->power_w : NAN, have ? a->superheat : NAN, have ? a->subcool : NAN, NAN};
    int dec[6] = {2, 2, 0, 1, 1, 0};
    for (int i = 0; i < 5; i++) { fmt_num(t, sizeof(t), v[i], dec[i]); if (i == 1 && !isnan(v[i])) strlcat(t, " kW", sizeof(t)); if (i == 2 && !isnan(v[i])) strlcat(t, " W", sizeof(t)); if (i >= 3 && !isnan(v[i])) strlcat(t, " K", sizeof(t)); ui_set_text(s_kv[i], t); }
    if (have && !isnan(a->evap_sat) && !isnan(a->cond_sat)) { char x[12], y[12]; fmt_num(x, sizeof(x), a->evap_sat, 1); fmt_num(y, sizeof(y), a->cond_sat, 1); snprintf(t, sizeof(t), "%s / %s", x, y); }
    else snprintf(t, sizeof(t), "–");
    ui_set_text(s_kv[5], t);

    uint32_t sg = have ? sig_of(a, 1) : sig_of(&(cl_assess_t){0}, 100 + cs.state);
    if (sg != s_sig) {
        s_sig = sg;
        lv_obj_clean(s_list);
        if (!have) {
            add_card("Ei analyysia vielä", cs.state == CL_OK ? "Odotetaan palvelimen ensimmäistä analyysia (noin 10 s)." :
                     "Analyytikko tulee palvelimelta (ARVIO-laskenta, kompressori- ja kylmäainetaulukot). Se vaatii Wi-Fi-yhteyden ja pilvikirjautumisen: Asetukset → Pilvi. Ilman niitä Mittaus-sivu näyttää silti Heltecin raakamittarit.",
                     NULL, C_DIM);
            if (cs.msg[0]) add_card("Pilven tila", cs.msg, NULL, cs.state == CL_ERROR ? C_RED : C_ORANGE);
        } else {
            if (a->estimated) {
                snprintf(b, sizeof(b), "Ilmavirtaa ei ole mitattu: teho ja COP lasketaan ARVIO-ilmavirrasta (lähde: %s).", a->flow_src[0] ? a->flow_src : "arvio");
                add_card("ARVIO käytössä", b, NULL, C_ORANGE);
            }
            if (!a->n) add_card("Ei havaintoja", "Palvelin ei palauttanut havaintoja tälle lukemalle.", NULL, C_DIM);
            for (int i = 0; i < a->n; i++) add_card(a->it[i].title, a->it[i].text, a->it[i].action, level_col(a->it[i].level));
        }
    }
    lv_free(a);
}
