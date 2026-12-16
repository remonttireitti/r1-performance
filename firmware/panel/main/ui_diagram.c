// Sivu 1: KAAVIO (etusivu) - web-sovelluksen R1Schematic-kaavion mukainen: painemittarit ylhäällä,
// sähkö keskellä, kylmäainepiiri alla ja yksiköiden sarakkeet sivuilla.
// Avainluvut (paineet mittarilaatikoissa, lämpötilat, sähkö) F32, otsikot ja tilat F16. Muut mittaukset seuraavalla sivulla.
#include "ui_common.h"
#include "ui_fmt.h"
#include "heltec.h"
#include "cloud.h"
#include "cfg.h"
#include "supervisor.h"
#include "payload.h"
#include "link_logic.h"
#include <stdio.h>
#include <string.h>
#include <math.h>

#define CW 976
// Web-kaavion tumma SCADA-paletti
#define K_SURFACE  lv_color_hex(0x1C212B)
#define K_READOUT  lv_color_hex(0x0F172A)
#define K_MUTED    lv_color_hex(0xA0AAB8)
#define K_FAINT    lv_color_hex(0x64748B)
#define K_LINE     lv_color_hex(0x475569)
#define K_SOFT     lv_color_hex(0x334155)
#define K_OUTLINE  lv_color_hex(0x64748B)
#define K_LOW      lv_color_hex(0x38BDF8)
#define K_HIGH     lv_color_hex(0xF97316)
#define K_LIQUID   lv_color_hex(0xF3D13C)
#define K_ACCENT   lv_color_hex(0x34D399)
#define K_MEAS     lv_color_hex(0x4ADE80)
#define K_EST      lv_color_hex(0xFBBF24)
#define K_ACTBG    lv_color_hex(0x12271D)
#define K_IDLEBG   lv_color_hex(0x171D26)

typedef struct { lv_obj_t *scale, *needle, *cap, *val, *tag, *ref, *der; int min, max; } gauge_t;
static gauge_t s_g[2];
static lv_obj_t *s_mode_chip, *s_mode_lbl, *s_rec_chip, *s_rec_lbl, *s_rec_dot;
static lv_obj_t *s_el_box, *s_el_val, *s_el_sub, *s_el_ch[3];
static lv_obj_t *s_alarm, *s_alarm_lbl;

// Piiri
static lv_obj_t *s_hx[2], *s_hx_lbl[2], *s_hx_coil[2], *s_comp, *s_comp_tri, *s_comp_lbl, *s_valve, *s_valve_lbl;
static lv_obj_t *s_pipe_s, *s_pipe_h, *s_pipe_la, *s_pipe_lb, *s_arr_s, *s_arr_h, *s_arr_l;
static lv_point_precise_t kSuct[2], kSuctArr[3], kHot[2], kHotArr[3];
static lv_point_precise_t kLiqA[3], kLiqB[3], kLiqArr[3];
static lv_point_precise_t kCoilE[9], kCoilC[9];
static lv_point_precise_t kComp[4], kValve1[4], kValve2[4];

// Lampotilat: 0 = putki T1/imu, 1 = putki T2/paisunta, 2..5 = sivusarakkeet
typedef struct { lv_obj_t *box, *name, *val, *tag; } tbox_t;
static tbox_t s_tb[6];
static lv_obj_t *s_side_title[2], *s_side_note[2];
static int s_built_layout = -1;   // 0 = tavallinen, 1 = ILP lammitys, 2 = ILP jaahdytys

static lv_obj_t *pipe(lv_obj_t *p, lv_point_precise_t *pts, uint32_t n, lv_color_t c, int w)
{
    lv_obj_t *l = lv_line_create(p);
    lv_line_set_points_mutable(l, pts, n);
    lv_obj_set_style_line_width(l, w, 0);
    lv_obj_set_style_line_color(l, c, 0);
    lv_obj_set_style_line_rounded(l, true, 0);
    lv_obj_set_pos(l, 0, 0);
    lv_obj_remove_flag(l, LV_OBJ_FLAG_CLICKABLE);
    return l;
}

static lv_obj_t *lbl(lv_obj_t *p, const char *t, const lv_font_t *f, lv_color_t c, int x, int y, int w)
{
    lv_obj_t *l = ui_mk_lbl(p, t, f, c, x, y);
    if (w > 0) { lv_obj_set_width(l, w); lv_obj_set_style_text_align(l, LV_TEXT_ALIGN_CENTER, 0); }
    return l;
}

static lv_obj_t *rect(lv_obj_t *p, int x, int y, int w, int h, lv_color_t bg, lv_color_t border, int r)
{
    lv_obj_t *o = lv_obj_create(p);
    lv_obj_remove_style_all(o);
    lv_obj_set_pos(o, x, y); lv_obj_set_size(o, w, h);
    lv_obj_set_style_bg_color(o, bg, 0);
    lv_obj_set_style_bg_opa(o, LV_OPA_COVER, 0);
    lv_obj_set_style_border_color(o, border, 0);
    lv_obj_set_style_border_width(o, 1, 0);
    lv_obj_set_style_radius(o, r, 0);
    lv_obj_remove_flag(o, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_remove_flag(o, LV_OBJ_FLAG_CLICKABLE);
    return o;
}

static void set_pts(lv_point_precise_t *d, const int xy[][2], int n) { for (int i = 0; i < n; i++) { d[i].x = xy[i][0]; d[i].y = xy[i][1]; } }
static void upd(lv_obj_t *l, lv_point_precise_t *pts, uint32_t n) { lv_line_set_points_mutable(l, pts, n); lv_obj_invalidate(l); }

// ---------- painemittari ----------
static void gauge_build(lv_obj_t *p, gauge_t *g, int cx, int cy, int r, const char *cap, lv_color_t accent, int mn, int mx)
{
    g->min = mn; g->max = mx;
    int size = 2 * r;
    g->scale = lv_scale_create(p);
    lv_obj_set_size(g->scale, size, size);
    lv_obj_set_pos(g->scale, cx - r, cy - r);
    lv_scale_set_mode(g->scale, LV_SCALE_MODE_ROUND_OUTER);
    lv_scale_set_range(g->scale, mn, mx);
    lv_scale_set_angle_range(g->scale, 270);
    lv_scale_set_rotation(g->scale, 135);
    lv_scale_set_total_tick_count(g->scale, mx - mn + 1);
    lv_scale_set_major_tick_every(g->scale, (mx - mn) <= 25 ? 5 : 10);
    lv_scale_set_label_show(g->scale, true);
    lv_obj_set_style_arc_color(g->scale, K_SOFT, LV_PART_MAIN);
    lv_obj_set_style_arc_width(g->scale, 2, LV_PART_MAIN);
    lv_obj_set_style_line_color(g->scale, K_LINE, LV_PART_ITEMS);
    lv_obj_set_style_length(g->scale, 4, LV_PART_ITEMS);
    lv_obj_set_style_line_color(g->scale, accent, LV_PART_INDICATOR);
    lv_obj_set_style_length(g->scale, 9, LV_PART_INDICATOR);
    lv_obj_set_style_line_width(g->scale, 2, LV_PART_INDICATOR);
    lv_obj_set_style_text_font(g->scale, F16, LV_PART_INDICATOR);
    lv_obj_set_style_text_color(g->scale, K_MUTED, LV_PART_INDICATOR);
    lv_obj_set_style_radial_offset(g->scale, 4, LV_PART_INDICATOR);
    lv_obj_set_style_bg_opa(g->scale, LV_OPA_TRANSP, LV_PART_MAIN);
    lv_obj_remove_flag(g->scale, LV_OBJ_FLAG_CLICKABLE);

    g->needle = lv_line_create(g->scale);
    lv_obj_set_style_line_width(g->needle, 3, 0);
    lv_obj_set_style_line_color(g->needle, lv_color_white(), 0);
    lv_obj_set_style_line_rounded(g->needle, true, 0);
    lv_scale_set_line_needle_value(g->scale, g->needle, r - 14, mn);
    lv_obj_add_flag(g->needle, LV_OBJ_FLAG_HIDDEN);
    rect(g->scale, r - 6, r - 6, 12, 12, lv_color_white(), lv_color_white(), LV_RADIUS_CIRCLE);

    g->cap = lbl(p, cap, F16, K_MUTED, cx - 130, cy - r - 22, 260);
    lv_obj_set_y(g->cap, 8);   // 0.1.16: ylemmäs, ettei mittarin ylin lukema (esim. 30) osu otsikkoon

    lv_obj_t *vb = rect(p, cx - 58, cy + 62, 116, 64, K_READOUT, K_SOFT, 4);
    g->val = lbl(vb, "–", F32, lv_color_white(), 0, 0, 116);
    lv_obj_align(g->val, LV_ALIGN_TOP_MID, 0, -1);
    g->tag = lbl(vb, "", F16, K_MEAS, 0, 0, 116);
    lv_obj_align(g->tag, LV_ALIGN_BOTTOM_MID, 0, 1);

    g->ref = lbl(p, "", F16, K_MUTED, cx < CW / 2 ? 4 : 652, cy + 128, 320);
    lv_obj_set_style_text_align(g->ref, cx < CW / 2 ? LV_TEXT_ALIGN_LEFT : LV_TEXT_ALIGN_RIGHT, 0);
    g->der = lbl(p, "", F16, K_MUTED, cx - 150, cy + 128, 300);
    lv_obj_add_flag(g->der, LV_OBJ_FLAG_HIDDEN);
}

static void gauge_set(gauge_t *g, float v, bool ok)
{
    if (!ok || isnan(v)) { lv_obj_add_flag(g->needle, LV_OBJ_FLAG_HIDDEN); return; }
    float c = v < g->min ? g->min : v > g->max ? g->max : v;
    lv_obj_remove_flag(g->needle, LV_OBJ_FLAG_HIDDEN);
    lv_scale_set_line_needle_value(g->scale, g->needle, lv_obj_get_width(g->scale) / 2 - 14, (int32_t)lroundf(c));
}

// ---------- lampotilalaatikot ----------
static void tbox_pipe(lv_obj_t *p, tbox_t *t, int w)
{
    t->box = rect(p, 0, 0, w, 84, K_READOUT, K_SOFT, 3);
    t->name = lbl(t->box, "", F16, K_MUTED, 0, 0, w - 2);
    t->val = lbl(t->box, "–", F32, lv_color_white(), 0, 19, w - 2);
    t->tag = lbl(t->box, "", F16, K_MEAS, 0, 60, w - 2);
}
static void tbox_side(lv_obj_t *p, tbox_t *t, int w)
{
    t->box = rect(p, 0, 0, w, 68, K_SURFACE, K_LINE, 3);
    t->name = ui_mk_lbl(t->box, "", F16, K_MUTED, 4, 0);
    lv_obj_set_width(t->name, w - 8);
    t->tag = ui_mk_lbl(t->box, "", F16, K_MEAS, 0, 0);
    lv_obj_align(t->tag, LV_ALIGN_TOP_RIGHT, -4, 24);
    t->val = ui_mk_lbl(t->box, "–", F32, lv_color_white(), 6, 20);
}
static void tbox_move(tbox_t *t, int x, int y) { lv_obj_set_pos(t->box, x, y); }
static void tbox_width(tbox_t *t, int w)
{
    lv_obj_set_width(t->box, w);
    lv_obj_set_width(t->name, w - 2); lv_obj_set_width(t->val, w - 2); lv_obj_set_width(t->tag, w - 2);
}

// Asettelu laitetyypin ja tilan mukaan. Koordinaatit sisaltoalueessa (976 x 484).
// L = 0 tavallinen: hoyrystin vasemmalla, sivut = keruu (T5/T6) ja lauhde (sis./ulos)
// L = 1 ILP lammitys: ulkoyksikko (hoyrystin) vasemmalla, sisayksikko (lauhdutin) oikealla
// L = 2 ILP jaahdytys: sisayksikko (hoyrystin) vasemmalla, ulkoyksikko (lauhdutin) oikealla
#define SIDE_W 214
#define HX_W 104
#define HX_H 124
#define LX 222
#define RX (CW - 222 - HX_W)
#define HX_Y 294
#define PIPE_Y (HX_Y + 52)
#define BOT_Y 462
#define COMP_CX (CW / 2)
#define COMP_R 38
#define VALVE_X 352

static void layout(lv_obj_t *tile, int L)
{
    (void)tile;
    bool ilp = L != 0;
    int hxL_r = LX + HX_W, hxR_l = RX;
    int cy = HX_Y + HX_H / 2;
    // Imuputki: vasen vaihtimen oikea reuna -> kompressori
    int a[2][2] = {{hxL_r, PIPE_Y}, {COMP_CX - COMP_R, PIPE_Y}}; set_pts(kSuct, a, 2);
    int b[2][2] = {{COMP_CX + COMP_R, PIPE_Y}, {hxR_l, PIPE_Y}}; set_pts(kHot, b, 2);
    int as[3][2] = {{COMP_CX - COMP_R - 12, PIPE_Y - 6}, {COMP_CX - COMP_R - 2, PIPE_Y}, {COMP_CX - COMP_R - 12, PIPE_Y + 6}}; set_pts(kSuctArr, as, 3);
    int ah[3][2] = {{hxR_l - 12, PIPE_Y - 6}, {hxR_l - 2, PIPE_Y}, {hxR_l - 12, PIPE_Y + 6}}; set_pts(kHotArr, ah, 3);
    // Neste: oikean vaihtimen pohja alas, venttiilin kautta vasemman pohjaan
    int la[3][2] = {{RX + HX_W / 2, HX_Y + HX_H}, {RX + HX_W / 2, BOT_Y}, {VALVE_X + 16, BOT_Y}}; set_pts(kLiqA, la, 3);
    int lb[3][2] = {{VALVE_X - 16, BOT_Y}, {LX + HX_W / 2, BOT_Y}, {LX + HX_W / 2, HX_Y + HX_H}}; set_pts(kLiqB, lb, 3);
    int al[3][2] = {{LX + HX_W / 2 - 6, HX_Y + HX_H + 12}, {LX + HX_W / 2, HX_Y + HX_H + 2}, {LX + HX_W / 2 + 6, HX_Y + HX_H + 12}}; set_pts(kLiqArr, al, 3);
    upd(s_pipe_s, kSuct, 2); upd(s_pipe_h, kHot, 2); upd(s_pipe_la, kLiqA, 3); upd(s_pipe_lb, kLiqB, 3);
    upd(s_arr_s, kSuctArr, 3); upd(s_arr_h, kHotArr, 3); upd(s_arr_l, kLiqArr, 3);

    // Putkien lampotilat
    if (!ilp) {
        // imu vasemmalla putkella (laatikko putken alla), kuumakaasu oikealla (putken alla),
        // paisunnan jalkeen venttiilin vasemmalla, neste oikealla (laatikot nesteputken ylla)
        lv_obj_set_style_border_color(s_tb[0].box, K_SOFT, 0);
        tbox_width(&s_tb[0], 128); tbox_width(&s_tb[1], 128);
        tbox_move(&s_tb[0], (hxL_r + COMP_CX - COMP_R) / 2 - 64, PIPE_Y - 92);
        tbox_move(&s_tb[1], (COMP_CX + COMP_R + hxR_l) / 2 - 64, PIPE_Y - 92);
        tbox_move(&s_tb[4], 376, BOT_Y - 90);
        tbox_move(&s_tb[5], 590, BOT_Y - 90);
        lv_obj_remove_flag(s_tb[4].box, LV_OBJ_FLAG_HIDDEN); lv_obj_remove_flag(s_tb[5].box, LV_OBJ_FLAG_HIDDEN);
    } else {
        // ILP: putkilla vain T1 (paksu putki) ja T2 (ohut putki). Lammityksessa paksu putki on kuumakaasu (oikealla),
        // jaahdytyksessa imukaasu (vasemmalla). T2 on ohut nesteputki pohjalla.
        bool t1_right = L == 1;
        tbox_width(&s_tb[0], 112); tbox_width(&s_tb[1], 112);
        if (t1_right) tbox_move(&s_tb[0], COMP_CX + COMP_R + 6, PIPE_Y - 92);
        else tbox_move(&s_tb[0], hxL_r + 6, PIPE_Y - 92);
        tbox_move(&s_tb[1], RX - 120, BOT_Y - 96);   // 0.1.16: ylemmäs, jotta MITATTU ei osu nesteputkeen
        lv_obj_add_flag(s_tb[4].box, LV_OBJ_FLAG_HIDDEN); lv_obj_add_flag(s_tb[5].box, LV_OBJ_FLAG_HIDDEN);
    }
    // Sivusarakkeet
    int sx[2] = {2, CW - 2 - SIDE_W};
    for (int i = 0; i < 2; i++) {
        lv_obj_set_pos(s_side_title[i], sx[i], HX_Y - 2);
        lv_obj_set_width(s_side_title[i], SIDE_W);
    }
    tbox_move(&s_tb[2], sx[0], HX_Y + 24);
    tbox_move(&s_tb[3], sx[0], HX_Y + 96);
    // oikea sarake kayttaa tb 2/3 vasemmalle; oikealle tarvitaan omat: kaytetaan side_note-laatikoita? ei
    (void)cy;
    lv_obj_set_y(s_comp_lbl, ilp ? PIPE_Y + COMP_R + 4 : PIPE_Y - 120);
    s_built_layout = L;
}

static lv_obj_t *s_tile;
static tbox_t s_rt[2];   // oikean sarakkeen laatikot
static tbox_t s_x[2];    // 0.1.16: T7/T8 (lauhdutinpuolen LoRa-solmu) ILP-asettelussa, keskella sahkomittarin alla

void ui_page_diagram_build(lv_obj_t *tile)
{
    s_tile = tile;
    // Kulmien merkit
    s_mode_chip = rect(tile, 0, 0, 190, 32, K_IDLEBG, K_LINE, 16);
    s_mode_lbl = lbl(s_mode_chip, "", F16, K_MUTED, 0, 3, 188);
    s_rec_chip = rect(tile, CW - 210, 0, 210, 32, K_IDLEBG, K_LINE, 4);
    s_rec_lbl = lbl(s_rec_chip, "", F16, K_MUTED, 10, 3, 170);
    lv_obj_set_style_text_align(s_rec_lbl, LV_TEXT_ALIGN_LEFT, 0);
    s_rec_dot = rect(s_rec_chip, 184, 11, 10, 10, K_FAINT, K_FAINT, LV_RADIUS_CIRCLE);

    // Sähkö keskellä
    s_el_box = rect(tile, 398, 0, 180, 112, K_READOUT, K_HIGH, 4);
    lv_obj_set_style_border_width(s_el_box, 2, 0);
    lbl(s_el_box, "SÄHKÖMITTARI", F16, K_MUTED, 0, 3, 176);
    s_el_val = lbl(s_el_box, "–", F32, lv_color_white(), 0, 28, 176);
    s_el_sub = lbl(s_el_box, "", F16, K_MUTED, 0, 74, 176);
    for (int i = 0; i < 3; i++) {
        s_el_ch[i] = lbl(s_el_box, "", F16, lv_color_white(), 4, 24 + i * 20, 170);
        lv_obj_set_style_text_align(s_el_ch[i], LV_TEXT_ALIGN_LEFT, 0);
        lv_label_set_long_mode(s_el_ch[i], LV_LABEL_LONG_DOT);
        lv_obj_add_flag(s_el_ch[i], LV_OBJ_FLAG_HIDDEN);
    }

    gauge_build(tile, &s_g[0], 236, 140, 64, "IMUPAINE", K_LOW, 0, 20);
    gauge_build(tile, &s_g[1], 740, 140, 64, "KORKEAPAINE", K_HIGH, 0, 60);

    // Putket
    s_pipe_la = pipe(tile, kLiqA, 3, K_LIQUID, 3);
    s_pipe_lb = pipe(tile, kLiqB, 3, K_LIQUID, 3);
    s_pipe_s = pipe(tile, kSuct, 2, K_LOW, 3);
    s_pipe_h = pipe(tile, kHot, 2, K_HIGH, 3);
    s_arr_s = pipe(tile, kSuctArr, 3, K_LOW, 3);
    s_arr_h = pipe(tile, kHotArr, 3, K_HIGH, 3);
    s_arr_l = pipe(tile, kLiqArr, 3, K_LIQUID, 3);

    // Vaihtimet ja kennoviivat
    for (int i = 0; i < 2; i++) {
        int x = i == 0 ? LX : RX;
        s_hx[i] = rect(tile, x, HX_Y, HX_W, HX_H, K_SURFACE, K_OUTLINE, 2);
        s_hx_lbl[i] = lbl(s_hx[i], i == 0 ? "Höyrystin" : "Lauhdutin", F16, K_MUTED, 0, 2, HX_W - 2);
        int x0 = x + 16, x1 = x + HX_W - 16, y0 = HX_Y + 36;
        int c[9][2] = {{x0, y0}, {x1, y0}, {x1, y0 + 14}, {x0, y0 + 14}, {x0, y0 + 28}, {x1, y0 + 28}, {x1, y0 + 42}, {x0, y0 + 42}, {x0, y0 + 56}};
        lv_point_precise_t *dst = i == 0 ? kCoilE : kCoilC;
        set_pts(dst, c, 9);
        // viimeinen pysty: korvaa viimeinen piste alas
        dst[8].x = x0; dst[8].y = y0 + 56;
        s_hx_coil[i] = pipe(tile, dst, 9, K_OUTLINE, 2);
    }
    // Kompressori
    s_comp = rect(tile, COMP_CX - COMP_R, PIPE_Y - COMP_R, 2 * COMP_R, 2 * COMP_R, K_SURFACE, K_OUTLINE, LV_RADIUS_CIRCLE);
    int t[4][2] = {{COMP_CX - 14, PIPE_Y - 17}, {COMP_CX + 20, PIPE_Y}, {COMP_CX - 14, PIPE_Y + 17}, {COMP_CX - 14, PIPE_Y - 17}};
    set_pts(kComp, t, 4);
    s_comp_tri = pipe(tile, kComp, 4, K_OUTLINE, 2);
    s_comp_lbl = lbl(tile, "Kompressori", F16, K_MUTED, COMP_CX - 70, PIPE_Y - COMP_R - 24, 140);
    // Paisuntaventtiili (pysty: kaksi kolmiota)
    int vx = VALVE_X, vy = BOT_Y;
    int v1[4][2] = {{vx - 14, vy - 20}, {vx + 14, vy - 20}, {vx, vy}, {vx - 14, vy - 20}};
    int v2[4][2] = {{vx - 14, vy + 20}, {vx + 14, vy + 20}, {vx, vy}, {vx - 14, vy + 20}};
    set_pts(kValve1, v1, 4); set_pts(kValve2, v2, 4);
    s_valve = pipe(tile, kValve1, 4, K_OUTLINE, 2);
    pipe(tile, kValve2, 4, K_OUTLINE, 2);
    s_valve_lbl = lbl(tile, "Paisuntaventtiili", F16, K_MUTED, vx + 24, vy - 30, 170);
    lv_obj_set_style_text_align(s_valve_lbl, LV_TEXT_ALIGN_LEFT, 0);
    
    

    // Lampotilat
    tbox_pipe(tile, &s_tb[0], 128);
    tbox_pipe(tile, &s_tb[1], 128);
    tbox_pipe(tile, &s_tb[4], 160);
    tbox_pipe(tile, &s_tb[5], 160);
    for (int i = 0; i < 2; i++) {
        s_side_title[i] = lbl(tile, "", F16, K_MUTED, 0, 0, SIDE_W);
        tbox_side(tile, &s_tb[2 + i], SIDE_W);
        tbox_side(tile, &s_rt[i], SIDE_W);
        s_side_note[i] = lbl(tile, "", F16, K_FAINT, 0, 0, SIDE_W);
    }
    layout(tile, 0);
    lv_obj_move_foreground(s_comp_lbl);
    // oikea sarake
    tbox_move(&s_rt[0], CW - 2 - SIDE_W, HX_Y + 24);
    tbox_move(&s_rt[1], CW - 2 - SIDE_W, HX_Y + 96);
    tbox_pipe(tile, &s_x[0], 160);
    tbox_pipe(tile, &s_x[1], 160);
    tbox_move(&s_x[0], CW / 2 - 180, 128);
    tbox_move(&s_x[1], CW / 2 - 8, 128);
    // 0.1.16: lampotilalaatikot putkien ja nuolten paalle, jotta MITATTU ei jaa viivan alle
    for (int i = 0; i < 6; i++) lv_obj_move_foreground(s_tb[i].box);
    for (int i = 0; i < 2; i++) lv_obj_move_foreground(s_rt[i].box);

    s_alarm = rect(tile, 363, 0, 250, 40, C_RED, C_RED, 8);
    lv_obj_add_flag(s_alarm, LV_OBJ_FLAG_HIDDEN);
    s_alarm_lbl = ui_mk_lbl(s_alarm, "Heltec ei vastaa", F24, C_TEXT, 0, 4); lv_obj_set_width(s_alarm_lbl, 250); lv_obj_set_style_text_align(s_alarm_lbl, LV_TEXT_ALIGN_CENTER, 0);
}

static void put(lv_obj_t *l, float v, int dec, const char *unit)
{
    char b[32]; fmt_num(b, sizeof(b), v, dec);
    if (!isnan(v) && unit) strlcat(b, unit, sizeof(b));
    ui_set_text(l, b);
}

static void tbox_set(tbox_t *t, const char *name, float v, bool measured_ok)
{
    ui_set_text(t->name, name);
    bool has = measured_ok && !isnan(v);
    put(t->val, has ? v : NAN, 1, " °C");
    ui_set_color(t->val, has ? lv_color_white() : K_FAINT);
    ui_set_text(t->tag, has ? "MITATTU" : "");
}

void ui_page_diagram_tick(void)
{
    heltec_t raw, h; uint32_t age;
    link_state_t ls = heltec_snapshot(&raw, &h, &age);
    cl_status_t cs; cloud_status(&cs);
    cl_assess_t as; bool have_as = cloud_assess(&as) && as.age_s < 60;
    bool nodata = ls == LINK_LOST || ls == LINK_NEVER;
    char b[64];

    // 0.1.18: kaavio on aina yleiskaavio (asettelu 0), tunnukset T1-T8 ja P1/P2. Laitetyyppi tulee palvelimen
    // projektilistasta (CFG_PROJ_EQ) ja sita kaytetaan vain ILP-tilamerkin nayttamiseen; ilman tietoa merkki piilossa.
    char eq[24]; eq[0] = 0; cfg_get_str(CFG_PROJ_EQ, eq, sizeof(eq));
    bool ilp = !strcmp(eq, "air_to_air_hp");
    bool heating = have_as ? assess_heating(&as, eq) : true;
    if (s_built_layout != 0) layout(s_tile, 0);

    // Tilan merkki (vain ILP, kuten webissa)
    if (ilp && have_as) {
        lv_obj_remove_flag(s_mode_chip, LV_OBJ_FLAG_HIDDEN);
        ui_set_text(s_mode_lbl, heating ? "LÄMMITYS · AUTO" : "JÄÄHDYTYS · AUTO");
    } else lv_obj_add_flag(s_mode_chip, LV_OBJ_FLAG_HIDDEN);

    // Tallennus
    bool rec = cs.project[0] && !cs.live_only;
    ui_set_text(s_rec_lbl, rec ? "TALLENNUS" : "EI TALLENNETA");
    ui_set_color(s_rec_lbl, rec ? K_ACCENT : K_MUTED);
    lv_obj_set_style_bg_color(s_rec_chip, rec ? K_ACTBG : K_IDLEBG, 0);
    lv_obj_set_style_border_color(s_rec_chip, rec ? K_ACCENT : K_LINE, 0);
    lv_obj_set_style_bg_color(s_rec_dot, rec ? K_ACCENT : K_FAINT, 0);

    // Sähkö
    bool el_sep = cfg_el_separate();
    payload_cfg_t epc = {.el_separate = el_sep, .el_cop_mask = cfg_el_cop_mask()};
    float pw = nodata ? NAN : payload_electrical_cop_w(&h, &epc);
    for (int i = 0; i < 3; i++) {
        if (!el_sep) { lv_obj_add_flag(s_el_ch[i], LV_OBJ_FLAG_HIDDEN); continue; }
        lv_obj_remove_flag(s_el_ch[i], LV_OBJ_FLAG_HIDDEN);
        char nm[32], w[16], line[64]; cfg_el_name(i, nm, sizeof(nm));
        bool on = !nodata && h.has_pw && h.pw.ok && h.pw.l[i].on;
        if (on) fmt_num(w, sizeof(w), h.pw.l[i].w, 0); else snprintf(w, sizeof(w), "–");
        bool cop = epc.el_cop_mask & (1 << i);
        snprintf(line, sizeof(line), "%s%s  %s%s", cop ? "" : "(", nm, w, on ? " W" : "");
        if (!cop) strlcat(line, ")", sizeof(line));
        ui_set_text(s_el_ch[i], line);
    }
    if (el_sep) { lv_obj_add_flag(s_el_val, LV_OBJ_FLAG_HIDDEN); lv_obj_add_flag(s_el_sub, LV_OBJ_FLAG_HIDDEN); }
    else {
        lv_obj_remove_flag(s_el_val, LV_OBJ_FLAG_HIDDEN); lv_obj_remove_flag(s_el_sub, LV_OBJ_FLAG_HIDDEN);
        if (isnan(pw)) { ui_set_text(s_el_val, "–"); ui_set_text(s_el_sub, "ei mitattua tehoa"); }
        else if (pw >= 1000) { put(s_el_val, pw / 1000.0f, 2, " kW"); ui_set_text(s_el_sub, ""); }
        else { put(s_el_val, pw, 0, " W"); ui_set_text(s_el_sub, ""); }
        if (!isnan(pw) && have_as && !isnan(as.cop)) {
            fmt_num(b, sizeof(b), as.cop, 2); char c[80]; snprintf(c, sizeof(c), "COP %s%s", b, as.estimated ? " · ARVIO" : "");
            ui_set_text(s_el_sub, c);
        }
    }

    // Paineet
    const char *pid[2];
    // 0.1.18: fyysiset tunnukset aina: p_low = P1 (vasen mittari), p_high = P2 (oikea mittari).
    pid[0] = "P1"; pid[1] = "P2";
    float pv[2] = {h.p_low, h.p_high}; float ratio[2] = {h.ratio_low, h.ratio_high}; int fl[2] = {h.fault_low, h.fault_high};
    for (int i = 0; i < 2; i++) {
        gauge_t *g = &s_g[i];
        ui_set_text(g->cap, pid[i]);
        pres_st_t ps = pressure_state(fl[i], h.fault_supply, ratio[i], h.v_supply);
        bool bad = nodata || ps == PRES_OPEN || ps == PRES_FAULT || ps == PRES_SUPPLY || isnan(pv[i]);
        const char *st = nodata ? "ei dataa" : ps == PRES_OPEN ? pressure_text(ps) : (ps == PRES_FAULT || ps == PRES_SUPPLY) ? pressure_text(ps) : isnan(pv[i]) ? "ei arvoa" : "MITATTU";
        put(g->val, bad ? NAN : pv[i], 2, "");
        ui_set_color(g->val, bad ? K_FAINT : lv_color_white());
        char tb[32]; snprintf(tb, sizeof(tb), bad ? "%s" : "bar · %s", st);
        ui_set_text(g->tag, tb);
        ui_set_color(g->tag, bad ? ((ps == PRES_FAULT || ps == PRES_SUPPLY) && !nodata ? C_RED : K_FAINT) : K_MEAS);
        gauge_set(g, pv[i], !bad);
        float sat = have_as ? (i == 0 ? as.evap_sat : as.cond_sat) : NAN;
        float dv = have_as ? (i == 0 ? as.superheat : as.subcool) : NAN;
        char n1[16], n2[16]; fmt_num(n1, sizeof(n1), sat, 1); fmt_num(n2, sizeof(n2), dv, 1);
        snprintf(b, sizeof(b), "%s %s%s · %s %s%s", i == 0 ? "Kyll.lämpö" : "Lauht.lämpö", n1, isnan(sat) ? "" : " °C",
                 i == 0 ? "Tulistus" : "Alijäähd.", n2, isnan(dv) ? "" : " K");
        ui_set_text(g->ref, b);
    }

    // 0.1.16: T7/T8 = lauhdesolmun kanavat 1/2 (t_cond_in/out). Tavallisessa asettelussa ne ovat oikean sarakkeen laatikot;
    // ILP-asettelussa ne naytetaan keskella sahkomittarin alla, jos Heltec lahettaa jommankumman.
    {
        bool have_x = false;   // 0.1.18: yleiskaaviossa T7/T8 ovat oikeassa sarakkeessa
        for (int i = 0; i < 2; i++) {
            if (have_x) lv_obj_remove_flag(s_x[i].box, LV_OBJ_FLAG_HIDDEN); else lv_obj_add_flag(s_x[i].box, LV_OBJ_FLAG_HIDDEN);
        }
        if (have_x) { tbox_set(&s_x[0], "T7", h.t_cond_in, true); tbox_set(&s_x[1], "T8", h.t_cond_out, true); }
    }

    // Lampotilat
    float tv[8] = {h.t_suction, h.t_discharge, h.t_expansion, h.t_liquid, h.t_evap_in, h.t_evap_out, h.t_cond_in, h.t_cond_out};
    bool ok = !nodata;
    if (true) {   // 0.1.18: aina yleiskaavion sijoittelu
        // 0.1.16: vain tunnukset, sama kanavatunnus kuin ILP:llä (t_suction T1, t_discharge T4, t_expansion T2, t_liquid T3)
        tbox_set(&s_tb[0], "T1", tv[0], ok);
        tbox_set(&s_tb[1], "T4", tv[1], ok);
        tbox_set(&s_tb[4], "T2", tv[2], ok);
        tbox_set(&s_tb[5], "T3", tv[3], ok);
        // 0.1.16: yleiskaavio, ei puoliotsikoita
        ui_set_text(s_side_title[0], "");
        ui_set_text(s_side_title[1], "");
        tbox_set(&s_tb[2], "T5", tv[4], ok);
        tbox_set(&s_tb[3], "T6", tv[5], ok);
        tbox_set(&s_rt[0], "T7", tv[6], ok);
        tbox_set(&s_rt[1], "T8", tv[7], ok);
    } else {
        tbox_set(&s_tb[0], "T1", tv[0], ok);
        tbox_set(&s_tb[1], "T2", tv[2], ok);
        int out_side = heating ? 0 : 1;   // ulkoyksikon sarake
        ui_set_text(s_side_title[0], "");   // 0.1.16: ULKOYKSIKKÖ/SISÄYKSIKKÖ poistettu
        ui_set_text(s_side_title[1], "");
        // ulkoyksikko: T3 kenno = t_liquid, T4 puhallus = t_discharge
        tbox_t outb[2], inb[2];
        if (out_side == 0) { outb[0] = s_tb[2]; outb[1] = s_tb[3]; inb[0] = s_rt[0]; inb[1] = s_rt[1]; }
        else { outb[0] = s_rt[0]; outb[1] = s_rt[1]; inb[0] = s_tb[2]; inb[1] = s_tb[3]; }
        tbox_set(&outb[0], "T3", tv[3], ok);
        tbox_set(&outb[1], "T4", tv[1], ok);
        tbox_set(&inb[0], "T5", tv[4], ok);
        tbox_set(&inb[1], "T6", tv[5], ok);
    }

    bool alarm = link_show_alarm(ls, sv_uptime_s() * 1000u);
    if (alarm) { ui_set_text(s_alarm_lbl, link_alarm_text()); lv_obj_remove_flag(s_alarm, LV_OBJ_FLAG_HIDDEN); lv_obj_move_foreground(s_alarm); }
    else lv_obj_add_flag(s_alarm, LV_OBJ_FLAG_HIDDEN);
}
